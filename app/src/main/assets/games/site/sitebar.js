(function () {
  if (window.__siteBarLoaded) return;
  window.__siteBarLoaded = 1;
  var P = [
    { h: '/', n: '起始页' },
    { h: '/wanji/', n: '玩机中心' },
    { h: '/root-plans/', n: 'Root 方案' },
    { h: '/root-plans/stable/', n: '永久工具库' },
    { h: '/root-plans/loaders/', n: '临时分支' },
    { h: '/root-plans/guide/', n: '方案总览' },
    { h: '/root-plans/guide/temp/', n: '临时专区' },
    { h: '/rootme/', n: '远程管理' },
    { h: './', n: '游戏中心' },
    { h: './records.html', n: '我的记录' },
    { h: '/links/', n: '常用网址' },
    { h: '/business/', n: '全部业务' },
    { h: '/sites/', n: '全部站点' },
    { h: '/overview/', n: '项目总览' }
  ];
  var here = location.pathname.replace(/index\.html$/, '');
  if (!here.endsWith('/')) here += '/';
  var css = document.createElement('style');
  css.textContent = '@keyframes sbIn{from{opacity:0}to{opacity:1}}' +
    '#sitebar{position:relative;margin:24px auto 16px;max-width:1100px;z-index:9;display:flex;gap:6px;overflow-x:auto;' +
    'padding:9px 12px calc(9px + env(safe-area-inset-bottom));background:rgba(13,17,23,.92);' +
    'border:1px solid rgba(255,255,255,.1);border-radius:14px;backdrop-filter:blur(16px);-webkit-backdrop-filter:blur(16px);' +
    'animation:sbIn .28s ease;scrollbar-width:none}' +
    '#sitebar::-webkit-scrollbar{display:none}' +
    '#sitebar a{flex:0 0 auto;font-size:12.5px;line-height:1;padding:9px 13px;border-radius:100px;' +
    'color:#b7c4d6;text-decoration:none;border:1px solid rgba(255,255,255,.12);background:rgba(255,255,255,.05);' +
    'white-space:nowrap;transition:.15s}' +
    '#sitebar a:active{transform:scale(.95)}' +
    '#sitebar a.on{background:#1e40af;border-color:#60a5fa;color:#fff;font-weight:600}' +
    '#sitebar .lab{flex:0 0 auto;font-size:11px;color:#5f6d86;align-self:center;padding:0 4px;letter-spacing:.5px}' +
    '@media (max-width:760px){#sitebar{position:fixed;left:0;right:0;bottom:0;margin:0;max-width:none;border-radius:14px 14px 0 0;' +
    'padding:6px 10px calc(6px + env(safe-area-inset-bottom));transform:translateY(calc(100% - 30px));transition:transform .24s ease;z-index:9998}' +
    '#sitebar.open{transform:translateY(0)}' +
    '#sitebar .lab{position:absolute;left:50%;top:0;height:30px;line-height:30px;transform:translateX(-50%);' +
    'font-size:11px;letter-spacing:1px;color:#7d8ba3;pointer-events:none}' +
    '#sitebar .lab:after{content:" ▴"}' +
    '#sitebar:not(.open) a{display:none}' +
    '#sitebar.open .lab:after{content:" ▾"}}' +
    '';
  document.head.appendChild(css);
  var bar = document.createElement('nav');
  bar.id = 'sitebar';
  var html = '<span class="lab">站内导航</span>';
  for (var i = 0; i < P.length; i++) {
    var on = (P[i].h === here) ? ' class="on"' : '';
    html += '<a href="' + P[i].h + '"' + on + '>' + P[i].n + '</a>';
  }
  bar.innerHTML = html;
  document.body.appendChild(bar);
  if (window.innerWidth <= 760) {
    bar.addEventListener('click', function (e) {
      if (e.target && e.target.tagName === 'A') return;
      bar.classList.toggle('open');
    });
    bar.addEventListener('touchstart', function (e) {
      if (e.target && e.target.tagName === 'A') return;
      e.preventDefault();
      bar.classList.toggle('open');
    }, { passive: false });
  }
})();
