// Called by Bubble.kt: the phase ('ready', 'listening' or 'transcribing') and whether the GPU mark shows.
const badge = document.querySelector('.dictation-badge')
const gpu = document.querySelector('.dictation-gpu')
const spinner = document.querySelector('.dictation-spinner')

function setPhase(phase) {
  badge.classList.toggle('listening', phase === 'listening')
  badge.classList.toggle('transcribing', phase === 'transcribing')
  gpu.classList.toggle('transcribing', phase === 'transcribing')
  spinner.hidden = phase !== 'transcribing'
}

function setGpu(loaded) {
  gpu.hidden = !loaded
}
