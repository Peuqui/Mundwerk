//! The call to the STT-Suite: `POST /transcribe` with the recording as a WAV file. The servers are tried in the
//! order of the settings (e.g. the direct cable first, the home network second). Only a server that cannot be
//! reached is skipped; one that answers with an error has answered, and that answer is what the user sees.

use std::time::Duration;

use reqwest::multipart::{Form, Part};
use reqwest::Client;
use serde::Deserialize;
use tokio::runtime::Runtime;

use crate::config::{Device, Server, Transcription};
use crate::Error;

/// The header the STT-Suite reads its token from (not `Authorization`, which belongs to a reverse proxy).
pub const TOKEN_HEADER: &str = "X-STT-Suite-Token";

/// What the STT-Suite answered, and which server it was.
#[derive(Debug, Clone, PartialEq)]
pub struct Transcript {
    pub text: String,
    pub server: String,
    pub device: String,
    pub engine: String,
}

#[derive(Deserialize)]
struct Answer {
    text: String,
    device: String,
    engine: String,
}

/// What `GET /status` tells that Mundwerk needs; the answer has many more fields.
#[derive(Deserialize)]
struct SuiteStatus {
    /// The computer the suite runs on, as its workers name it in `host`.
    machine: String,
    /// Every GPU worker that holds a model now: the suite's own and those of other computers in its automatic list.
    gpu_workers: Vec<GpuWorker>,
}

#[derive(Deserialize)]
struct GpuWorker {
    host: String,
}

impl SuiteStatus {
    /// Whether a dictation with `device` can run on a GPU that has a model loaded. `cuda` makes the suite use its
    /// own GPU only; `auto` may take any worker of the list.
    fn gpu_usable(&self, device: Device) -> bool {
        match device {
            Device::Cpu => false,
            Device::Cuda => self.gpu_workers.iter().any(|worker| worker.host == self.machine),
            Device::Auto => !self.gpu_workers.is_empty(),
        }
    }
}

#[derive(Deserialize)]
struct Refusal {
    error: String,
    detail: String,
}

pub struct SttClient {
    // The async client inside a runtime of its own: the blocking client streams a multipart body from another
    // thread and then reports a refused connection and an early answer (401 before the upload is done) as a
    // body error, so neither the fallback nor the refusal would work.
    runtime: Runtime,
    client: Client,
    server: Server,
    transcription: Transcription,
}

impl SttClient {
    /// # Errors
    /// The HTTP client or its runtime cannot be built.
    pub fn new(server: Server, transcription: Transcription) -> Result<Self, Error> {
        let runtime = tokio::runtime::Builder::new_current_thread().enable_all().build()?;
        // No overall time limit (the async client sets none): a long dictation takes as long as it takes on the CPU.
        let client = Client::builder()
            .connect_timeout(Duration::from_millis(server.connect_timeout_ms))
            .user_agent(concat!("Mundwerk/", env!("CARGO_PKG_VERSION")))
            .build()
            .map_err(|error| Error::Server(error.to_string()))?;
        Ok(Self { runtime, client, server, transcription })
    }

    /// Transcribe one recording (`wav`: the whole WAV file).
    ///
    /// # Errors
    /// [`Error::Unreachable`] when no server could be reached (each with its reason); [`Error::Refused`] when
    /// one answered with an error; [`Error::Server`] for an answer that is not what the STT-Suite sends.
    pub fn transcribe(&self, wav: &[u8]) -> Result<Transcript, Error> {
        self.first_reachable(|url| self.runtime.block_on(self.send(url, wav)))
    }

    /// Whether a model is loaded on a GPU that a dictation with the settings' device can use (`GET /status`), asked
    /// of the servers in the same order as `transcribe`.
    ///
    /// # Errors
    /// As [`SttClient::transcribe`].
    pub fn on_gpu(&self) -> Result<bool, Error> {
        let status = self.first_reachable(|url| self.runtime.block_on(self.status(url)))?;
        Ok(status.gpu_usable(self.transcription.device))
    }

    /// The first answer of the servers in the order of the settings; only a server that cannot be reached is skipped.
    fn first_reachable<T>(&self, mut ask: impl FnMut(&str) -> Result<T, Attempt>) -> Result<T, Error> {
        let mut unreachable = Vec::new();
        for url in &self.server.urls {
            match ask(url) {
                Err(Attempt::Unreachable(reason)) => unreachable.push(format!("{url}: {reason}")),
                Err(Attempt::Failed(error)) => return Err(error),
                Ok(answer) => return Ok(answer),
            }
        }
        Err(Error::Unreachable(unreachable))
    }

    async fn status(&self, url: &str) -> Result<SuiteStatus, Attempt> {
        let request = self.authorized(self.client.get(format!("{}/status", url.trim_end_matches('/'))));
        let body = Self::body(url, request).await?;
        serde_json::from_str(&body).map_err(|error| Attempt::Failed(Error::Server(format!("{url}: {error}: {body}"))))
    }

    fn authorized(&self, request: reqwest::RequestBuilder) -> reqwest::RequestBuilder {
        if self.server.token.is_empty() {
            request
        } else {
            request.header(TOKEN_HEADER, &self.server.token)
        }
    }

    /// The body of a successful answer; an error status becomes the refusal the suite sends.
    async fn body(url: &str, request: reqwest::RequestBuilder) -> Result<String, Attempt> {
        let response = request.send().await.map_err(|error| {
            if error.is_connect() {
                Attempt::Unreachable(error.to_string())
            } else {
                Attempt::Failed(Error::Server(format!("{url}: {error}")))
            }
        })?;
        let status = response.status();
        let body = response.text().await.map_err(|error| Attempt::Failed(Error::Server(format!("{url}: {error}"))))?;
        if status.is_success() {
            return Ok(body);
        }
        let refusal: Refusal = serde_json::from_str(&body)
            .map_err(|_| Attempt::Failed(Error::Server(format!("{url}: {status} {body}"))))?;
        Err(Attempt::Failed(Error::Refused { status: status.as_u16(), code: refusal.error, detail: refusal.detail }))
    }

    async fn send(&self, url: &str, wav: &[u8]) -> Result<Transcript, Attempt> {
        let file = Part::bytes(wav.to_vec())
            .file_name("dictation.wav")
            .mime_str("audio/wav")
            .map_err(|error| Attempt::Failed(Error::Server(error.to_string())))?;
        // No engine or model: the STT-Suite uses what it has set for the device.
        let form = Form::new()
            .part("file", file)
            .text("device", self.transcription.device.as_str())
            .text("language", self.transcription.language.clone());
        let request =
            self.authorized(self.client.post(format!("{}/transcribe", url.trim_end_matches('/'))).multipart(form));
        let body = Self::body(url, request).await?;
        let answer: Answer = serde_json::from_str(&body)
            .map_err(|error| Attempt::Failed(Error::Server(format!("{url}: {error}: {body}"))))?;
        Ok(Transcript { text: answer.text, server: url.to_owned(), device: answer.device, engine: answer.engine })
    }
}

enum Attempt {
    /// No connection: the next server may take it.
    Unreachable(String),
    /// The server was there; what went wrong is the answer.
    Failed(Error),
}

#[cfg(test)]
mod tests {
    use std::io::{Read, Write};
    use std::net::TcpListener;

    use super::*;
    use crate::config::{Config, DEFAULT_CONFIG};

    const MACHINE: &str = "Mini";

    fn status(hosts: &[&str]) -> SuiteStatus {
        SuiteStatus {
            machine: MACHINE.into(),
            gpu_workers: hosts.iter().map(|host| GpuWorker { host: (*host).into() }).collect(),
        }
    }

    #[test]
    fn cpu_never_uses_a_gpu() {
        for hosts in [&[][..], &[MACHINE], &["Aragon"]] {
            assert!(!status(hosts).gpu_usable(Device::Cpu), "{hosts:?}");
        }
    }

    #[test]
    fn cuda_needs_a_worker_of_the_suites_own_machine() {
        assert!(status(&[MACHINE]).gpu_usable(Device::Cuda));
        assert!(status(&["Aragon", MACHINE]).gpu_usable(Device::Cuda));
        assert!(!status(&["Aragon"]).gpu_usable(Device::Cuda));
        assert!(!status(&[]).gpu_usable(Device::Cuda));
    }

    #[test]
    fn auto_takes_any_worker() {
        assert!(status(&[MACHINE]).gpu_usable(Device::Auto));
        assert!(status(&["Aragon"]).gpu_usable(Device::Auto));
        assert!(!status(&[]).gpu_usable(Device::Auto));
    }

    #[test]
    fn parses_the_status_and_ignores_the_rest() {
        let body = r#"{"version":"1.2","machine":"Mini","queue":{"depth":0},"gpu_workers":[
            {"host":"Aragon","engine":"parakeet","model":"parakeet-fp32","busy":false,"ttl_remaining_seconds":1763},
            {"host":"Mini","engine":"whisper","model":"large","busy":true,"ttl_remaining_seconds":null}]}"#;
        let parsed: SuiteStatus = serde_json::from_str(body).unwrap();
        assert_eq!(parsed.machine, "Mini");
        let hosts: Vec<_> = parsed.gpu_workers.iter().map(|worker| worker.host.as_str()).collect();
        assert_eq!(hosts, ["Aragon", "Mini"]);
    }

    /// A server that answers one request with `body` and reports what it was asked.
    fn serve(body: &'static str) -> (String, std::thread::JoinHandle<String>) {
        let listener = TcpListener::bind("127.0.0.1:0").unwrap();
        let url = format!("http://{}", listener.local_addr().unwrap());
        let handle = std::thread::spawn(move || {
            let (mut stream, _) = listener.accept().unwrap();
            let mut buffer = [0_u8; 4096];
            let read = stream.read(&mut buffer).unwrap();
            let response =
                format!("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: {}\r\nConnection: close\r\n\r\n{body}", body.len());
            stream.write_all(response.as_bytes()).unwrap();
            String::from_utf8_lossy(&buffer[..read]).into_owned()
        });
        (url, handle)
    }

    fn client(urls: Vec<String>, device: Device) -> SttClient {
        let mut config = Config::parse(DEFAULT_CONFIG).unwrap();
        config.server.urls = urls;
        config.server.token = "secret".into();
        config.transcription.device = device;
        SttClient::new(config.server, config.transcription).unwrap()
    }

    #[test]
    fn on_gpu_asks_the_second_server_when_the_first_is_gone() {
        let (live, request) = serve(r#"{"machine":"Mini","gpu_workers":[{"host":"Aragon"}]}"#);
        // A port nobody listens on: refused at once.
        let nobody = "http://127.0.0.1:9".to_owned();
        assert!(client(vec![nobody, live], Device::Auto).on_gpu().unwrap());
        let request = request.join().unwrap().to_lowercase();
        assert!(request.starts_with("get /status "), "{request}");
        assert!(request.contains("x-stt-suite-token: secret"), "{request}");
    }

    #[test]
    fn on_gpu_applies_the_device_to_the_answer() {
        let (live, request) = serve(r#"{"machine":"Mini","gpu_workers":[{"host":"Aragon"}]}"#);
        assert!(!client(vec![live], Device::Cuda).on_gpu().unwrap());
        request.join().unwrap();
    }

    #[test]
    fn on_gpu_names_every_unreachable_server() {
        match client(vec!["http://127.0.0.1:9".into(), "http://127.0.0.1:10".into()], Device::Auto).on_gpu() {
            Err(Error::Unreachable(reasons)) => assert_eq!(reasons.len(), 2),
            other => panic!("expected unreachable, got {other:?}"),
        }
    }
}
