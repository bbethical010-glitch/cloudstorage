/* Small template helpers so the mockup pages can repeat phone chrome without copy-paste. */
(function () {
  const ms = (n, fill) => `<span class="ms${fill ? ' fill' : ''}" aria-hidden="true">${n}</span>`;
  const statusBar = (dark) => `<div class="status"${dark ? ' style="color:#fff"' : ''}><span>9:41</span><span class="ic">${ms('signal_cellular_alt')}${ms('wifi')}${ms('battery_5_bar')}</span></div>`;
  const NAV = [['home', 'Home'], ['folder', 'Files'], ['swap_vert', 'Activity'], ['link', 'Sharing'], ['more_horiz', 'More']];
  const nav = (on) => `<div class="nav">${NAV.map(([i, l]) => `<div class="${l === on ? 'on' : ''}"><span class="pill">${ms(i, l === on)}</span>${l}</div>`).join('')}</div>`;
  const wordmark = (size = 20) => `<span class="wordmark" style="font-size:${size}px"><span class="dots"><i></i><i></i><i></i></span>enablit</span>`;

  const HOME = {
    off: { title: 'Your cloud is resting', hint: 'Tap it to turn it on' },
    starting: { title: 'Waking up…', hint: 'This takes a few seconds' },
    on: { title: 'Your cloud is on', hint: 'Tap it to turn it off' },
    busy: { title: 'Moving 3 files', hint: 'Report.pdf and 2 more · 62%' },
    waiting: { title: 'Getting back online…', hint: 'Your files are safe. Nothing to do.' },
    local: { title: 'Only on your Wi-Fi', hint: 'Enablit online is taking a short break' },
    nofolder: { title: 'Can’t find your folder', hint: 'Plug the USB drive back in' },
    offline: { title: 'Waiting for internet', hint: 'Turn on Wi-Fi or mobile data' },
    needs: { title: 'Needs your help', hint: 'One quick fix below' }
  };

  function home(state, opts = {}) {
    const h = HOME[state];
    const linkCard = state === 'off'
      ? `<div class="card soft" style="text-align:center"><p class="t-sub">When it’s on, you’ll get a link to open your files from any browser.</p></div>`
      : `<div class="card"><div class="row" style="margin-bottom:8px"><b style="font-size:14px">Your link</b><span class="spacer"></span><span class="t-small">Works in any browser</span></div>
         <div class="linkbox">${ms('link')}<span>enablit.link/7KQ-29F</span><span class="spacer"></span>${ms('content_copy')}</div>
         <div class="row" style="margin-top:10px"><a class="btn sm block">${ms('qr_code_2')}Show code</a><a class="btn sm block">${ms('ios_share')}Send link</a></div></div>`;
    const extra = opts.extra || `<div class="row" style="margin-top:12px;gap:8px">${ms('hard_drive_2')}<div style="flex:1"><div class="row" style="font-size:12.5px"><b>Enablit Files</b><span class="spacer"></span><span class="t-small">38 GB free</span></div><div class="progress" style="height:8px;margin-top:4px"><i style="width:70%"></i></div></div></div>`;
    return `<div class="phone">${statusBar()}<div class="body">
      <div class="apphead">${wordmark()}<span class="avatar">P</span></div>
      <div class="hero"><div class="el" data-state="${state}"></div><div class="state">${h.title}</div><div class="hint">${h.hint}</div></div>
      <div style="margin-top:14px">${opts.card || linkCard}</div>${extra}
    </div>${nav('Home')}</div>`;
  }

  window.Mock = { ms, statusBar, nav, wordmark, home, HOME };
})();
