// The badge moves along with the pointer (badge.rs moves the window); this page only shows whether it listens (the
// bars move, the rim is red) or transcribes (still and grey), and, while a model is loaded on a GPU that the dictation
// can use, the small GPU mark (the suite's, grey with the badge).
const STATUS_EVENT = 'mundwerk://status'
const GPU_EVENT = 'mundwerk://gpu'
const badge = document.querySelector('.dictation-badge')
const gpu = document.querySelector('.dictation-gpu')

window.__TAURI__.event.listen(STATUS_EVENT, ({ payload }) => {
  const transcribing = payload.state !== 'listening'
  badge.classList.toggle('listening', !transcribing)
  badge.classList.toggle('transcribing', transcribing)
  gpu.classList.toggle('transcribing', transcribing)
})

window.__TAURI__.event.listen(GPU_EVENT, ({ payload }) => {
  gpu.hidden = !payload
})
