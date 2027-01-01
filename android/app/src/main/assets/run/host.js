// Between the app and the worker that runs the program. The program never runs here,
// so this page can always end it.
addEventListener('message', (first) => {
  const app = first.ports[0]
  if (!app) return
  let worker
  app.onmessage = (e) => {
    const order = JSON.parse(e.data)
    if (order.stop) { worker?.terminate(); return }
    worker = new Worker('work.js', { type: 'module' })
    worker.onmessage = (m) => app.postMessage(JSON.stringify(m.data))
    worker.onerror = (m) => { m.preventDefault(); app.postMessage(JSON.stringify({ done: { code: 70, error: m.message || 'The runner could not start.' } })) }
    worker.postMessage(order)
  }
  app.postMessage('{"ready":true}')
}, { once: true })
