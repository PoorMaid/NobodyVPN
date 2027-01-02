(function () {
  if (window.NbAI) return;
  var PRESETS = [
    { host: "gpt.me", input: ["#cg-input", "textarea#cg-input"], send: ["button.cg-send", "button#cg-send", "#cg-send", 'button[aria-label="发送"]'], reply: [".cg-md"] },
    { host: "chagpt.ai", input: ["#chat-input", "textarea#chat-input", 'div[contenteditable="true"]'], send: ['button[aria-label="发送"]', 'button[type="submit"]'], reply: [".prose-chat"] },
    { host: "nokeep.ai", input: ["textarea.prompt-box__field", "textarea"], send: ['button.send-pill[aria-label="发送"]', ".send-pill", 'button[type="submit"]'], reply: [".app-answer .md"] },
    { host: "codenews.cc", input: ["#textbox", 'textarea[placeholder*="回车发送"]', "textarea"], send: ['#send'], enterOnly: true, reply: ['div[name="response"]', '[class*="response"]'] },
    { host: "homiwork.com", input: ["#message-input", "textarea.comp-ta"], send: ["#send-message-button", "button.btn-generate"], reply: [".markdown-content"] },
    { host: "agent123.codenews.cc", input: ["#user-input", "textarea.input-box"], send: ["button.send-btn", ".send-btn"], reply: [".ai-content"] }
  ];
  var st = { phase: "idle", msg: "", n: 0, total: 0 };
  function nowPreset() {
    var h = (location.hostname || "").toLowerCase();
    for (var i = 0; i < PRESETS.length; i++) if (h.indexOf(PRESETS[i].host) >= 0) return PRESETS[i];
    return null;
  }
  function sleep(ms) {
    return new Promise(function (r) { setTimeout(r, ms); });
  }
  function rectOf(n) {
    try { return n.getBoundingClientRect(); } catch (e) { return { width: 0, height: 0, top: 0, left: 0 }; }
  }
  function boxOk(n) {
    if (!n) return false;
    try {
      var cs = getComputedStyle(n);
      if (cs.visibility === "hidden" || cs.display === "none") return false;
      var op = parseFloat(cs.opacity);
      if (!isNaN(op) && op <= 0.05) return false;
      if (n.offsetParent === null && cs.position !== "fixed") return false;
      if (n.getAttribute("aria-hidden") === "true") return false;
      var r = rectOf(n);
      return r.width > 2 && r.height > 2;
    } catch (e) {
      return false;
    }
  }
  function usable(n) {
    if (!boxOk(n)) return false;
    if (n.disabled) return false;
    if (n.getAttribute("aria-disabled") === "true") return false;
    if (/(^|\s)disabled(\s|$)/.test(String(n.className || ""))) return false;
    return true;
  }
  function isSearch(n) {
    try {
      var s = (n.getAttribute("placeholder") || "") + " " + (n.getAttribute("aria-label") || "") + " " + (n.getAttribute("type") || "") + " " + (n.id || "") + " " + String(n.className || "");
      return /搜索|search/i.test(s);
    } catch (e) {
      return true;
    }
  }
  function pick(list) {
    if (!list) return null;
    for (var i = 0; i < list.length; i++) {
      var nodes;
      try { nodes = document.querySelectorAll(list[i]); } catch (e) { continue; }
      for (var k = nodes.length - 1; k >= 0; k--) if (boxOk(nodes[k])) return nodes[k];
    }
    return null;
  }
  function collect(root, out, depth) {
    if (!root || depth > 6 || out.length > 80) return;
    try {
      var list = root.querySelectorAll('textarea,[contenteditable="true"],[role="textbox"],input[type="text"],input:not([type])');
      for (var i = 0; i < list.length; i++) out.push(list[i]);
      var all = root.querySelectorAll("*");
      for (var j = 0; j < all.length && j < 1500; j++) if (all[j].shadowRoot) collect(all[j].shadowRoot, out, depth + 1);
      var frames = root.querySelectorAll("iframe");
      for (var f = 0; f < frames.length; f++) {
        try { var d = frames[f].contentDocument; if (d) collect(d, out, depth + 1); } catch (e) {}
      }
    } catch (e) {}
  }
  function inputEl() {
    var p = nowPreset();
    var hit = p ? pick(p.input) : null;
    if (hit) return hit;
    var out = [];
    collect(document, out, 0);
    var best = null;
    var bestScore = -1;
    for (var i = 0; i < out.length; i++) {
      var n = out[i];
      if (!boxOk(n)) continue;
      if (n.disabled || n.readOnly) continue;
      if (n.getAttribute("contenteditable") === "false") continue;
      if (isSearch(n)) continue;
      var r = rectOf(n);
      if (r.width < 60 || r.height < 10) continue;
      var score = r.width * Math.min(r.height, 220) + r.top * 2;
      if (score > bestScore) { bestScore = score; best = n; }
    }
    return best;
  }
  function val(n) {
    if (!n) return "";
    if (n.tagName === "TEXTAREA" || n.tagName === "INPUT") return String(n.value || "");
    return String(n.innerText || n.textContent || "");
  }
  function setValue(n, t) {
    if (n.tagName === "TEXTAREA" || n.tagName === "INPUT") {
      var proto = n.tagName === "TEXTAREA" ? window.HTMLTextAreaElement.prototype : window.HTMLInputElement.prototype;
      var desc = Object.getOwnPropertyDescriptor(proto, "value");
      if (desc && desc.set) desc.set.call(n, t); else n.value = t;
      n.dispatchEvent(new Event("input", { bubbles: true }));
      n.dispatchEvent(new Event("change", { bubbles: true }));
      return true;
    }
    try {
      var range = document.createRange();
      range.selectNodeContents(n);
      var sel = window.getSelection();
      sel.removeAllRanges();
      sel.addRange(range);
      if (!document.execCommand("insertText", false, t)) {
        n.innerText = t;
        n.dispatchEvent(new InputEvent("input", { bubbles: true, data: t }));
      }
    } catch (e) {
      n.innerText = t;
    }
    return true;
  }
  function flat(s) {
    return String(s || "").replace(/\s+/g, "").replace(/[\u200b-\u200f]/g, "");
  }
  function tailOk(n, t) {
    var got = flat(val(n));
    var want = flat(t);
    if (!want) return true;
    if (got.length >= want.length - 3 && got.slice(-12) === want.slice(-12)) return true;
    return got.indexOf(want.slice(-8)) >= 0 && got.length >= want.length - 8;
  }
  function pressEnter(n) {
    var types = ["keydown", "keypress", "keyup"];
    for (var i = 0; i < types.length; i++) {
      n.dispatchEvent(new KeyboardEvent(types[i], { key: "Enter", code: "Enter", keyCode: 13, which: 13, bubbles: true, cancelable: true }));
    }
  }
  function sendBtn(el) {
    var p = nowPreset();
    if (p && p.send && p.send.length) {
      var hit = pick(p.send);
      if (hit && hit !== el && usable(hit)) return hit;
    }
    var cands = ['button[aria-label*="发送"]', 'button[aria-label*="Send" i]', 'button[title*="发送"]', 'button[type="submit"]', 'button[class*="send"]', 'button[id*="send"]', 'div[role="button"][class*="send"]'];
    for (var i = 0; i < cands.length; i++) {
      var b = pick([cands[i]]);
      if (b && b !== el && usable(b)) return b;
    }
    var btns = document.querySelectorAll('button,[role="button"]');
    for (var k = 0; k < btns.length && k < 300; k++) {
      var t = ((btns[k].innerText || "") + " " + (btns[k].getAttribute("aria-label") || "") + " " + (btns[k].getAttribute("title") || "")).toLowerCase();
      if (t.indexOf("发送") >= 0 || t.indexOf("send") >= 0) {
        if (usable(btns[k]) && btns[k] !== el) return btns[k];
      }
    }
    return null;
  }
  function challenge() {
    try {
      if (document.querySelector(".g-recaptcha, iframe[src*=\"recaptcha\"], #challenge-form")) return "此站点弹了人机校验";
      var t = ((document.body && document.body.innerText) || "").slice(0, 4000);
      if (/请输入验证码|拖动滑块|人机验证|完成验证|verify you are human/i.test(t)) return "此站点要求先过验证";
      if (/登录|登入|sign in|log in|扫码登录|密码/.test(t) && document.querySelectorAll('input[type="password"]').length > 0) return "此站点要求登录";
      return "";
    } catch (e) {
      return "";
    }
  }
  function generating(el) {
    try {
      var stops = document.querySelectorAll('button[aria-label*="停止"],button[aria-label*="Stop" i],button[class*="stop"]');
      for (var i = 0; i < stops.length; i++) if (boxOk(stops[i])) return true;
      if (el && el.getAttribute("aria-busy") === "true") return true;
      return false;
    } catch (e) {
      return false;
    }
  }
  async function typeText(el, text) {
    var t = String(text || "");
    try { el.focus(); el.click(); } catch (e) {}
    await sleep(120);
    setValue(el, "");
    await sleep(60);
    setValue(el, t);
    await sleep(160);
    st.n = flat(val(el)).length;
    st.total = flat(t).length;
    if (!tailOk(el, t)) {
      var step = t.length > 1500 ? 300 : 150;
      var i = 0;
      var stall = 0;
      while (i < t.length) {
        i = Math.min(t.length, i + step);
        setValue(el, t.slice(0, i));
        st.n = i;
        st.total = t.length;
        await sleep(60 + Math.random() * 60);
        var got = flat(val(el)).length;
        if (got < Math.min(i, t.length) - 3) {
          stall++;
          if (stall >= 8) break;
        } else {
          stall = 0;
        }
      }
      await sleep(120);
      if (!tailOk(el, t)) {
        try {
          el.focus();
          var r = document.createRange();
          r.selectNodeContents(el);
          var s = window.getSelection();
          s.removeAllRanges();
          s.addRange(r);
          document.execCommand("insertText", false, t);
        } catch (e) {}
        await sleep(260);
        if (!tailOk(el, t)) {
          throw new Error("输入没落进输入框，只进去 " + flat(val(el)).length + "/" + flat(t).length + " 字");
        }
      }
    }
    st.n = flat(val(el)).length;
    st.total = flat(t).length;
  }
  async function askImpl(q) {
    st.phase = "working";
    st.msg = "定位输入框";
    st.n = 0;
    st.total = flat(q).length;
    var el = inputEl();
    if (!el) {
      for (var i = 0; i < 10; i++) {
        await sleep(400);
        el = inputEl();
        if (el) break;
        st.msg = "等页面出现输入框 · 第 " + (i + 1) + " 次";
      }
    }
    if (!el) {
      st.phase = "need-input";
      st.msg = "页面上没有可用输入框";
      return;
    }
    st.msg = "写入问题";
    await typeText(el, q);
    if (generating(el)) {
      st.msg = "页面还在生成，等它停下";
      for (var g = 0; g < 20; g++) {
        await sleep(500);
        if (!generating(el)) break;
      }
    }
    st.msg = "点发送";
    await sleep(200);
    var box = inputEl() || el;
    var btn = null;
    var p = nowPreset();
    if (!(p && p.enterOnly)) {
      for (var w = 0; w < 40; w++) {
        btn = sendBtn(box);
        if (btn) break;
        await sleep(250);
      }
    }
    if (btn) {
      try { btn.click(); } catch (e) {}
      st.phase = "sent";
      st.msg = "已点发送按钮";
      return;
    }
    if (box.form && box.form.requestSubmit) {
      try { box.form.requestSubmit(); st.phase = "sent"; st.msg = "已提交表单"; return; } catch (e) {}
    }
    pressEnter(box);
    st.phase = "sent";
    st.msg = "已回车发送";
  }
  function read() {
    var p = nowPreset();
    var sels = [];
    if (p && p.reply) sels = sels.concat(p.reply);
    sels = sels.concat(['[data-message-author-role="assistant"]', ".prose-chat", ".cg-md", ".ai-content", ".markdown-content", ".app-answer .md", '[class*="prose"]', '[class*="markdown"]', '[class*="answer"]', 'div[name="response"]', "article", "main"]);
    for (var i = 0; i < sels.length; i++) {
      var nodes;
      try { nodes = document.querySelectorAll(sels[i]); } catch (e) { continue; }
      for (var k = nodes.length - 1; k >= 0; k--) {
        var txt = (nodes[k].innerText || "").replace(/\s+/g, " ").trim();
        if (txt.length > 6) return JSON.stringify({ c: nodes.length, t: txt.slice(0, 4000), b: 0 });
      }
    }
    var body = ((document.body && document.body.innerText) || "").replace(/\s+/g, " ").trim();
    return JSON.stringify({ c: 0, t: body.slice(-4000), b: 1 });
  }
  function diag() {
    var p = nowPreset();
    var out = [];
    collect(document, out, 0);
    var vis = 0;
    for (var i = 0; i < out.length; i++) if (boxOk(out[i])) vis++;
    var el = inputEl();
    var lines = [];
    lines.push("地址 " + location.href);
    lines.push("标题 " + ((document.title || "").slice(0, 60) || "无"));
    lines.push("站点配方 " + (p ? p.host : "通用推断"));
    lines.push("输入框候选 " + out.length + " 个，可见 " + vis + " 个，命中 " + (el ? (el.tagName + (el.id ? "#" + el.id : "")) : "无"));
    var btn = sendBtn(el);
    lines.push("发送按钮 " + (btn ? ((btn.innerText || btn.getAttribute("aria-label") || btn.className || "命中").toString().slice(0, 30)) : "未匹配"));
    var ch = challenge();
    lines.push("拦截 " + (ch || "无"));
    var body = ((document.body && document.body.innerText) || "").replace(/\s+/g, " ").trim();
    lines.push("正文 " + body.length + " 字");
    lines.push("正文开头 " + body.slice(0, 80));
    return lines.join("\n");
  }
  window.NbAI = {
    ask: function (q) {
      askImpl(String(q || "")).catch(function (e) {
        st.phase = "error";
        st.msg = String((e && e.message) || e);
      });
      return JSON.stringify(st);
    },
    state: function () {
      return JSON.stringify(st);
    },
    read: read,
    diag: diag,
    site: function () {
      var p = nowPreset();
      return p ? p.host : "";
    }
  };
})();
