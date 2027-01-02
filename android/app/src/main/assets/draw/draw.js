// Draws what an answer writes as text: a diagram (Mermaid), a formula (KaTeX) or candles (Lightweight Charts).
// The app hands over one job after another and takes a picture of the first two. There is no network here.
(() => {
  const it = document.getElementById('it')
  const loaded = {}
  const load = (src) => loaded[src] ??= new Promise((ok, no) => { const s = document.createElement('script'); s.src = src; s.onload = ok; s.onerror = () => no(new Error(`${src} is missing`)); document.head.append(s) })
  let count = 0
  const SOFT = ['#BFE3D9', '#FFE2A1', '#C9DAF5', '#F6CFC5', '#DCD0F0', '#CFE8B9', '#F5D1E3', '#C5E6EE', '#E8DCC2', '#D5DAD8', '#FFD3A8', '#BCD9C4']
  const PALE = ['#1F5F53', '#7A5A12', '#2F4F80', '#7C3B31', '#54427F', '#42661F', '#74385A', '#205E70', '#62522E', '#4A5552', '#7F4B17', '#2C5B3C']
  // A line that begins in Kurdish or Arabic reads from the right, also with numbers and signs in it. The marks change the order only, not the place.
  const order = (svg) => {
    for (const line of svg.querySelectorAll('text:not(:has(tspan)), tspan.row, tspan:not(.row):not(.row tspan)')) {
      if (!/^[^\p{L}]*[\p{Script=Arabic}\p{Script=Hebrew}]/u.test(line.textContent)) continue
      const walk = document.createTreeWalker(line, NodeFilter.SHOW_TEXT)
      const texts = []
      while (walk.nextNode()) texts.push(walk.currentNode)
      texts[0].data = '\u2067' + texts[0].data
      texts.at(-1).data += '\u2069'
    }
  }

  const diagram = async (job) => {
    await load('mermaid.min.js')
    const c = job.colors
    mermaid.initialize({
      startOnLoad: false, securityLevel: 'strict', theme: 'base', fontFamily: 'Alfa', htmlLabels: false, flowchart: { htmlLabels: false, useMaxWidth: false },
      suppressErrorRendering: true, maxTextSize: 30000, maxEdges: 400,
      // What the text of a diagram may not set for itself.
      secure: ['secure', 'securityLevel', 'startOnLoad', 'maxTextSize', 'maxEdges', 'suppressErrorRendering', 'fontFamily', 'themeCSS'],
      themeVariables: {
        darkMode: job.dark, fontFamily: 'Alfa', fontSize: '15px', background: c.sheet, primaryColor: c.mint, primaryTextColor: c.ink, primaryBorderColor: c.accent, lineColor: c.muted,
        secondaryColor: c.soft, tertiaryColor: c.soft, textColor: c.ink, noteBkgColor: c.soft, noteTextColor: c.ink, noteBorderColor: c.line, edgeLabelBackground: c.sheet,
        pieStrokeColor: c.sheet, pieOuterStrokeColor: c.line, pieOpacity: '1', pieTitleTextSize: '18px', todayLineColor: c.error,
        ...Object.fromEntries((job.dark ? PALE : SOFT).flatMap((x, i) => [[`pie${i + 1}`, x], [`cScale${i}`, x], [`cScaleLabel${i}`, c.ink]])),
      },
    })
    const { svg } = await mermaid.render('d' + ++count, job.text)
    it.innerHTML = svg
    const s = it.firstElementChild
    order(s)
    const box = s.viewBox.baseVal
    s.style.maxWidth = 'none'
    // Larger than it is shown, so that it stays sharp when it is enlarged, but no larger than a picture may be.
    const scale = Math.min(1.5, (job.most ?? 1400) / Math.max(box.width, box.height))
    s.setAttribute('width', box.width * scale)
    s.setAttribute('height', box.height * scale)
    return scale
  }

  const formula = async (job) => {
    await load('katex/katex.min.js')
    it.style.color = job.colors.ink
    it.style.fontSize = job.size + 'px'
    // Some signs reach a little beyond the box that is measured.
    it.style.padding = job.kind === 'block' ? '5px 4px' : '1px'
    // trust stays off: a formula brings no links, pictures or styles of its own.
    katex.render(job.text, it, { displayMode: job.kind === 'block', throwOnError: true, strict: 'ignore', trust: false, maxExpand: 300, maxSize: 20, output: 'html' })
  }

  let chart
  const candles = async (job) => {
    await load('charts.js')
    const C = LightweightCharts
    const c = job.colors
    const box = document.getElementById('chart')
    box.style.display = 'block'
    box.replaceChildren()
    chart?.remove()
    chart = C.createChart(box, {
      autoSize: true, layout: { background: { color: c.sheet }, textColor: c.muted, fontFamily: 'Alfa, sans-serif', fontSize: 12, panes: { separatorColor: c.line } },
      grid: { vertLines: { color: c.line }, horzLines: { color: c.line } }, crosshair: { mode: C.CrosshairMode.Normal },
      rightPriceScale: { borderColor: c.line }, timeScale: { borderColor: c.line, timeVisible: job.step < 86400, rightOffset: 4 }, localization: { locale: 'en-US' },
    })
    const closes = job.bars.map((b) => b[4])
    const main = chart.addSeries(C.CandlestickSeries, { upColor: c.accent, borderUpColor: c.accent, wickUpColor: c.accent, downColor: c.error, borderDownColor: c.error, wickDownColor: c.error, priceFormat: { type: 'price', precision: job.digits, minMove: 1 / 10 ** job.digits } })
    main.setData(job.bars.map((b) => ({ time: b[0], open: b[1], high: b[2], low: b[3], close: b[4] })))
    const volume = chart.addSeries(C.HistogramSeries, { priceScaleId: '', priceFormat: { type: 'volume' }, lastValueVisible: false, priceLineVisible: false })
    volume.priceScale().applyOptions({ scaleMargins: { top: 0.86, bottom: 0 } })
    volume.setData(job.bars.map((b) => ({ time: b[0], value: b[5], color: (b[4] >= b[1] ? c.accent : c.error) + '55' })))
    for (const [n, color] of job.lines) {
      let sum = 0
      const data = []
      closes.forEach((x, i) => { sum += x; if (i >= n) sum -= closes[i - n]; if (i >= n - 1) data.push({ time: job.bars[i][0], value: sum / n }) })
      chart.addSeries(C.LineSeries, { color, lineWidth: 2, priceLineVisible: false, lastValueVisible: false, crosshairMarkerVisible: false }).setData(data)
    }
    if (job.marks.length) C.createSeriesMarkers(main, job.marks.map(([time, kind, text]) => kind === 'out'
      ? { time, position: 'aboveBar', shape: 'circle', color: c.ink, text }
      : { time, position: kind === 'long' ? 'belowBar' : 'aboveBar', shape: kind === 'long' ? 'arrowUp' : 'arrowDown', color: kind === 'long' ? c.accent : c.error, text }))
    const last = job.bars.length
    chart.timeScale().setVisibleLogicalRange({ from: last - Math.min(last, 90), to: last + 3 })
  }

  const draw = async (job) => {
    it.replaceChildren()
    it.removeAttribute('style')
    await document.fonts.load('16px Alfa', 'کوردی')
    if (job.kind === 'candles') { await candles(job); return { ok: true } }
    const scale = await (job.kind === 'diagram' ? diagram : formula)(job) ?? 1
    await document.fonts.ready
    const r = it.getBoundingClientRect()
    return { ok: true, scale, width: Math.ceil(r.width), height: Math.ceil(r.height) }
  }

  addEventListener('message', (first) => {
    const app = first.ports[0]
    if (!app) return
    let turn = Promise.resolve()
    app.onmessage = (e) => {
      const job = JSON.parse(e.data)
      turn = turn.then(() => draw(job)).catch((x) => ({ ok: false, error: String(x?.message ?? x).slice(0, 400) })).then((out) => app.postMessage(JSON.stringify({ id: job.id, ...out })))
    }
    app.postMessage('{"ready":true}')
  })
})()
