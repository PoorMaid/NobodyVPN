(function () {
  var V = '1.2.0';
  if (window.NBEdit && window.NBEdit.v === V) { return; }
  if (window.NBEdit && window.NBEdit.destroy) { try { window.NBEdit.destroy(); } catch (e) {} }

  var ACC = '#FFC300';
  var BG = 'rgba(12,14,18,.96)';
  var CARD = 'rgba(255,255,255,.07)';
  var LINE = 'rgba(255,255,255,.12)';
  var TXT = '#EDF3F9';
  var SUB = '#9FB1C2';
  var BAD = '#FF6B5E';

  var mode = false;
  var picked = null;
  var outlines = [];
  var history = [];
  var locked = [];
  var lockedMap = {};
  var net = { on: false, log: [], drop: false, rules: [], seq: 0, hookedFetch: false, hookedXhr: false };
  var host = null;
  var root = null;
  var bar = null;
  var tip = null;
  var drag = null;
  var moved = 0;

  function el(tag, css, html) {
    var d = document.createElement(tag);
    if (css) d.setAttribute('style', css);
    if (html != null) d.innerHTML = html;
    return d;
  }

  function ensureHost() {
    if (host && host.isConnected) return;
    host = document.createElement('div');
    host.id = '__nbedit_host';
    host.setAttribute('style', 'position:fixed;inset:0;pointer-events:none;z-index:2147483000;');
    document.documentElement.appendChild(host);
    root = host;
    bar = el('div', 'position:fixed;left:8px;right:8px;bottom:10px;display:none;flex-direction:column;gap:6px;padding:8px;border-radius:14px;background:' + BG + ';border:1px solid ' + LINE + ';pointer-events:auto;box-shadow:0 10px 30px rgba(0,0,0,.45);font:12px/1.5 -apple-system,system-ui,sans-serif;color:' + TXT + ';');
    host.appendChild(bar);
    tip = el('div', 'position:fixed;left:8px;top:8px;padding:6px 10px;border-radius:10px;background:' + BG + ';border:1px solid ' + LINE + ';color:' + TXT + ';font:12px/1.4 -apple-system,system-ui,sans-serif;pointer-events:none;display:none;max-width:80%;');
    host.appendChild(tip);
  }

  function say(text) {
    ensureHost();
    tip.textContent = text;
    tip.style.display = 'block';
    clearTimeout(say._t);
    say._t = setTimeout(function () { tip.style.display = 'none'; }, 1600);
  }

  function btn(label, fn, danger) {
    var b = el('button', 'flex:0 0 auto;padding:7px 11px;border-radius:10px;border:1px solid ' + LINE + ';background:' + CARD + ';color:' + (danger ? BAD : TXT) + ';font:12px/1.2 inherit;', label);
    b.onclick = function (ev) { ev.stopPropagation(); ev.preventDefault(); fn(); };
    return b;
  }

  function row(children) {
    var r = el('div', 'display:flex;gap:6px;flex-wrap:wrap;align-items:center;');
    for (var i = 0; i < children.length; i++) r.appendChild(children[i]);
    return r;
  }

  function label(text) {
    return el('div', 'font-size:11px;color:' + SUB + ';padding:0 2px;', text);
  }

  function snapshot() {
    try {
      history.push(document.documentElement.outerHTML);
      if (history.length > 8) history.shift();
    } catch (e) {}
  }

  function describe(node) {
    if (!node) return 'none';
    var s = node.tagName ? node.tagName.toLowerCase() : 'node';
    if (node.id) s += '#' + node.id;
    if (node.className && typeof node.className === 'string') {
      var c = node.className.trim().split(/\s+/).slice(0, 2).join('.');
      if (c) s += '.' + c;
    }
    var t = (node.textContent || '').replace(/\s+/g, ' ').trim().slice(0, 24);
    if (t) s += ' 「' + t + '」';
    return s;
  }

  function paint(node) {
    if (!node || node.nodeType !== 1) return;
    if (node === host || (host && host.contains(node))) return;
    if (!node.__nbBox) {
      node.__nbBox = { outline: node.style.outline, offset: node.style.outlineOffset, pos: node.style.position, drag: node.__nbDrag || false };
      node.style.outline = '1px dashed ' + ACC;
      node.style.outlineOffset = '-1px';
      outlines.push(node);
    }
  }

  function unpaintAll() {
    for (var i = 0; i < outlines.length; i++) {
      var n = outlines[i];
      if (!n || !n.__nbBox) continue;
      n.style.outline = n.__nbBox.outline || '';
      n.style.outlineOffset = n.__nbBox.offset || '';
      n.__nbBox = null;
    }
    outlines = [];
  }

  function repaintAll() {
    unpaintAll();
    var nodes = document.body ? document.body.querySelectorAll('*') : [];
    for (var i = 0; i < nodes.length && i < 4000; i++) paint(nodes[i]);
  }

  function select(node) {
    if (!node || node.nodeType !== 1) return;
    if (node === host || (host && host.contains(node))) return;
    if (picked && picked !== node && picked.__nbTA != null) {
      picked.style.touchAction = picked.__nbTA;
      picked.__nbTA = null;
    }
    if (node.__nbTA == null) node.__nbTA = node.style.touchAction || '';
    node.style.touchAction = 'none';
    picked = node;
    paint(node);
    node.style.outline = '2px solid ' + ACC;
    node.style.outlineOffset = '-2px';
    showBar();
    say(describe(node));
  }

  function pickFromPoint(x, y) {
    var list = document.elementsFromPoint(x, y) || [];
    for (var i = 0; i < list.length; i++) {
      var n = list[i];
      if (n === host || (host && host.contains(n)) || n === document.documentElement) continue;
      if (n.tagName === 'HTML' || n.tagName === 'BODY') continue;
      return n;
    }
    return document.body;
  }

  function showBar() {
    ensureHost();
    bar.innerHTML = '';
    bar.style.display = 'flex';
    if (!picked) {
      bar.appendChild(label('点一下页面里的元素即可选中，虚线框表示可编辑'));
      bar.appendChild(row([btn('显示全部边框', function () { repaintAll(); say('已标记 ' + outlines.length + ' 个元素'); }), btn('退出编辑', function () { off(); })]));
      return;
    }
    var info = describe(picked);
    var r = picked.getBoundingClientRect();
    bar.appendChild(label('已选中：' + info + ' · ' + Math.round(r.width) + '×' + Math.round(r.height)));
    bar.appendChild(row([
      btn('拖动', function () { startDrag(); }),
      btn('改文字', function () { editText(); }),
      btn('放大', function () { scale(1.1); }),
      btn('缩小', function () { scale(0.9); }),
      btn('透明', function () { fade(); }),
      btn('删除', function () { snapshot(); picked.remove(); picked = null; bar.style.display = 'none'; say('已删除'); }, true)
    ]));
    bar.appendChild(row([
      btn('改属性', function () { editAttr(); }),
      btn('改样式', function () { editCss(); }),
      btn('上移一层', function () { lift(1); }),
      btn('下移一层', function () { lift(-1); }),
      btn('还原元素', function () { restoreNode(); }),
      btn('取消选中', function () { picked = null; showBar(); })
    ]));
  }

  function askForm(opts, onOk) {
    ensureHost();
    var mask = el('div', 'position:fixed;inset:0;background:rgba(0,0,0,.5);z-index:2147483001;display:flex;align-items:flex-end;justify-content:center;padding:10px;pointer-events:auto;');
    var card = el('div', 'width:100%;max-width:520px;box-sizing:border-box;background:' + BG + ';border:1px solid ' + LINE + ';border-radius:16px;padding:12px;color:' + TXT + ';font:13px/1.55 -apple-system,system-ui,sans-serif;display:flex;flex-direction:column;gap:8px;');
    card.appendChild(el('div', 'font-size:14px;font-weight:600;', opts.title || ''));
    if (opts.desc) card.appendChild(el('div', 'font-size:11px;color:' + SUB + ';word-break:break-all;white-space:pre-wrap;', opts.desc));
    var inputs = [];
    var fields = opts.fields || [];
    for (var i = 0; i < fields.length; i++) {
      var f = fields[i];
      if (f.label) card.appendChild(el('div', 'font-size:11px;color:' + SUB + ';', f.label));
      var box = document.createElement(f.multiline ? 'textarea' : 'input');
      box.value = f.value == null ? '' : f.value;
      if (f.placeholder) box.setAttribute('placeholder', f.placeholder);
      box.setAttribute('style', 'width:100%;box-sizing:border-box;min-height:' + (f.multiline ? '96px' : '38px') + ';max-height:34vh;resize:none;padding:9px 10px;border-radius:10px;border:1px solid ' + LINE + ';background:rgba(255,255,255,.06);color:' + TXT + ';font:13px/1.5 -apple-system,system-ui,sans-serif;outline:none;');
      card.appendChild(box);
      inputs.push(box);
    }
    if (opts.chips && opts.chips.length) {
      var chipRow = el('div', 'display:flex;gap:6px;flex-wrap:wrap;');
      for (var c = 0; c < opts.chips.length; c++) {
        (function (text) {
          var chip = btn(text, function () {
            if (inputs.length) inputs[0].value = text;
          });
          chipRow.appendChild(chip);
        })(opts.chips[c]);
      }
      card.appendChild(chipRow);
    }
    var actions = el('div', 'display:flex;gap:8px;justify-content:flex-end;padding-top:2px;');
    actions.appendChild(btn('取消', function () { close(); }));
    actions.appendChild(btn(opts.ok || '应用', function () {
      var values = [];
      for (var k = 0; k < inputs.length; k++) values.push(inputs[k].value);
      close();
      try { onOk(values); } catch (e) { say('操作失败：' + (e && e.message ? e.message : e)); }
    }));
    card.appendChild(actions);
    mask.appendChild(card);
    mask.onclick = function (ev) { if (ev.target === mask) close(); };
    host.appendChild(mask);
    function close() {
      try { if (mask.parentNode) mask.parentNode.removeChild(mask); } catch (e) {}
    }
    if (inputs.length) {
      inputs[0].focus();
      setTimeout(function () {
        try { inputs[0].setSelectionRange(inputs[0].value.length, inputs[0].value.length); } catch (e) {}
      }, 80);
    }
  }

  function textPreview(node) {
    var t = (node.textContent || '').replace(/\s+/g, ' ').trim();
    return t.length > 40 ? t.slice(0, 40) + '…' : (t || '（这个元素没有文字）');
  }

  function startDrag() {
    if (!picked) return;
    var n = picked;
    snapshot();
    if (!n.__nbDrag) {
      n.__nbDrag = { pos: n.style.position, left: n.style.left, top: n.style.top, transform: n.style.transform, z: n.style.zIndex };
    }
    var cs = getComputedStyle(n);
    if (cs.position === 'static') n.style.position = 'relative';
    if (!n.style.zIndex || cs.zIndex === 'auto') n.style.zIndex = '9998';
    n.style.cursor = 'move';
    if (!n.__nbTouchAction) n.__nbTouchAction = n.style.touchAction || '';
    n.style.touchAction = 'none';
    say('拖动模式：按住元素任意位置拖动，松手落位');
  }

  function editText() {
    if (!picked) return;
    var target = picked;
    var kids = target.children.length;
    askForm({
      title: '修改文字',
      desc: '正在修改：' + describe(target) + '\n当前文字：' + textPreview(target),
      fields: [{ value: (target.textContent || '').trim(), multiline: true, placeholder: '这里写新的文字，支持 <b>加粗</b> 这类 HTML 片段' }],
      ok: '写入'
    }, function (values) {
      var value = values[0];
      snapshot();
      if (kids > 0 && /<[a-z][\s\S]*>/i.test(value)) target.innerHTML = value;
      else target.textContent = value;
      flash(target);
      say('已写入：' + textPreview(target));
      showBar();
    });
  }

  function parseNum(text, base) {
    var v = parseFloat(String(text).replace(/[^\d.\-]/g, ''));
    return isNaN(v) ? base : v;
  }

  function scale(k) {
    if (!picked) return;
    snapshot();
    var cs = getComputedStyle(picked).transform;
    var cur = 1;
    if (cs && cs !== 'none') {
      var m = cs.match(/matrix\(([^)]+)\)/);
      if (m) cur = parseFloat(m[1].split(',')[0]) || 1;
    }
    var next = Math.max(0.1, Math.min(8, cur * k));
    picked.style.transform = 'scale(' + next.toFixed(3) + ')';
    picked.style.transformOrigin = picked.style.transformOrigin || 'center center';
    say('缩放 ' + Math.round(next * 100) + '%');
  }

  function fade() {
    if (!picked) return;
    snapshot();
    var cur = getComputedStyle(picked).opacity;
    var v = parseNum(cur, 1);
    var next = v >= 1 ? 0.5 : (v >= 0.5 ? 0.2 : 1);
    picked.style.opacity = String(next);
    say('透明度 ' + Math.round(next * 100) + '%');
  }

  function lift(dir) {
    if (!picked) return;
    snapshot();
    var cs = getComputedStyle(picked);
    var z = parseInt(cs.zIndex, 10);
    if (isNaN(z)) z = 0;
    picked.style.zIndex = String(z + dir * 10);
    say('层级 ' + picked.style.zIndex);
  }

  function editAttr() {
    if (!picked) return;
    var target = picked;
    askForm({
      title: '修改属性',
      desc: '正在修改：' + describe(target) + '\n值留空表示删除这个属性',
      fields: [
        { label: '属性名', value: target.id ? 'id' : '', placeholder: '如 id / class / data-id / src' },
        { label: '属性值', value: '' }
      ],
      chips: ['id', 'class', 'href', 'src', 'title', 'alt', 'data-id', 'aria-label'],
      ok: '写入'
    }, function (values) {
      var name = (values[0] || '').trim();
      if (!name) { say('属性名不能为空'); return; }
      var value = values[1] == null ? '' : values[1];
      snapshot();
      if (value === '') target.removeAttribute(name);
      else target.setAttribute(name, value);
      say(name + (value === '' ? ' 已删除' : ' = ' + value));
      showBar();
    });
  }

  function editCss() {
    if (!picked) return;
    var target = picked;
    var cs = getComputedStyle(target);
    askForm({
      title: '修改样式',
      desc: '正在修改：' + describe(target) + '\n当前 color=' + cs.color + ' · font-size=' + cs.fontSize + ' · display=' + cs.display,
      fields: [
        { label: '样式名', value: 'color', placeholder: '如 color / background / width / font-size' },
        { label: '样式值', value: cs.color }
      ],
      chips: ['color', 'background', 'width', 'height', 'font-size', 'display', 'margin', 'padding', 'border-radius', 'opacity'],
      ok: '写入'
    }, function (values) {
      var prop = (values[0] || '').trim();
      var value = (values[1] || '').trim();
      if (!prop) { say('样式名不能为空'); return; }
      snapshot();
      if (value === '') target.style.removeProperty(prop);
      else target.style.setProperty(prop, value, 'important');
      flash(target);
      say(prop + (value === '' ? ' 已清除' : ' = ' + value));
      showBar();
    });
  }

  function restoreNode() {
    if (!picked || !picked.__nbDrag) { say('这个元素还没被改过'); return; }
    var b = picked.__nbDrag;
    picked.style.position = b.pos || '';
    picked.style.left = b.left || '';
    picked.style.top = b.top || '';
    picked.style.transform = b.transform || '';
    picked.style.zIndex = b.z || '';
    picked.style.cursor = '';
    picked.__nbDrag = null;
    say('元素已还原');
  }

  function findDraggable(node) {
    var cur = node;
    while (cur && cur !== document.body && cur !== document.documentElement) {
      if (cur.__nbDrag) return cur;
      cur = cur.parentNode;
    }
    return null;
  }

  function translateOf(node) {
    var t = node.style.transform || '';
    var m = /translate\(\s*(-?[\d.]+)px\s*,\s*(-?[\d.]+)px\s*\)/.exec(t);
    var rest = t.replace(/translate\(\s*-?[\d.]+px\s*,\s*-?[\d.]+px\s*\)\s*/, '').trim();
    return { x: m ? parseFloat(m[1]) : 0, y: m ? parseFloat(m[2]) : 0, rest: rest };
  }

  var press = null;

  function onPointerDown(ev) {
    if (!mode) return;
    if (ev && ev.pointerType === 'touch') return;
    if (host && host.contains(ev.target)) return;
    if (press) endPress();
    var raw = pickFromPoint(ev.clientX, ev.clientY);
    if (!raw) return;
    var node = findDraggable(raw) || raw;
    if (node !== picked) select(node);
    press = { x: ev.clientX, y: ev.clientY, node: node, id: ev.pointerId, moved: false };
    document.addEventListener('pointermove', onPressMove, true);
    document.addEventListener('pointerup', onPressUp, true);
    document.addEventListener('pointercancel', onPressUp, true);
    if (ev.cancelable) ev.preventDefault();
    ev.stopPropagation();
  }

  function onPressMove(ev) {
    if (!press) return;
    var dx = ev.clientX - press.x;
    var dy = ev.clientY - press.y;
    if (!press.moved && Math.abs(dx) + Math.abs(dy) > 5) {
      press.moved = true;
      beginDragMove(ev, press.node, press.x, press.y);
    }
    if (press.moved) applyDrag(ev);
    if (ev.cancelable) ev.preventDefault();
  }

  function onPressUp(ev) {
    if (press && press.moved && ev && ev.type === 'pointercancel') applyDrag(ev);
    endPress();
  }

  function endPress() {
    document.removeEventListener('pointermove', onPressMove, true);
    document.removeEventListener('pointerup', onPressUp, true);
    document.removeEventListener('pointercancel', onPressUp, true);
    var moved = press && press.moved;
    press = null;
    if (moved) stopDrag();
  }

  function touchAt(ev) {
    if (!ev.touches || !ev.touches.length) return null;
    return ev.touches[0];
  }

  var holdTimer = null;
  var holdNode = null;
  var holdX = 0;
  var holdY = 0;

  function clearHold() {
    if (holdTimer) {
      clearTimeout(holdTimer);
      holdTimer = null;
    }
    holdNode = null;
  }

  function onTouchStart(ev) {
    if (!mode) return;
    if (host && host.contains(ev.target)) return;
    if (press) return;
    var touch = touchAt(ev);
    if (!touch) {
      if (ev.touches && ev.touches.length) return;
      return;
    }
    var raw = pickFromPoint(touch.clientX, touch.clientY);
    if (!raw) return;
    var node = findDraggable(raw) || raw;
    if (node === picked) {
      press = { x: touch.clientX, y: touch.clientY, node: node, id: -1, moved: false, touch: true };
      if (ev.cancelable) ev.preventDefault();
      return;
    }
    select(node);
    clearHold();
    holdNode = node;
    holdX = touch.clientX;
    holdY = touch.clientY;
    holdTimer = setTimeout(function () {
      holdTimer = null;
      if (!mode || !holdNode) return;
      var target = holdNode;
      holdNode = null;
      select(target);
      press = { x: holdX, y: holdY, node: target, id: -1, moved: false, touch: true };
      say('按住已生效，移动手指即可拖动');
    }, 280);
  }

  function onTouchMove(ev) {
    var touch = touchAt(ev);
    if (!touch) return;
    if (!press) {
      if (holdTimer && (Math.abs(touch.clientX - holdX) + Math.abs(touch.clientY - holdY) > 12)) clearHold();
      return;
    }
    if (!press.touch) return;
    var dx = touch.clientX - press.x;
    var dy = touch.clientY - press.y;
    if (!press.moved && Math.abs(dx) + Math.abs(dy) > 4) {
      press.moved = true;
      beginDragMove({ pointerId: -1, clientX: touch.clientX, clientY: touch.clientY }, press.node, press.x, press.y);
    }
    if (press.moved) {
      applyDrag({ clientX: touch.clientX, clientY: touch.clientY });
      if (ev.cancelable) ev.preventDefault();
      if (ev.stopPropagation) ev.stopPropagation();
    }
  }

  function onTouchEnd(ev) {
    clearHold();
    if (!press || !press.touch) return;
    var moved = press.moved;
    press = null;
    if (moved) stopDrag();
  }

  function beginDragMove(ev, node, startX, startY) {
    if (drag) stopDrag();
    if (!node.__nbDrag) {
      node.__nbDrag = { pos: node.style.position, left: node.style.left, top: node.style.top, transform: node.style.transform, z: node.style.zIndex };
    }
    snapshot();
    var cs = getComputedStyle(node);
    var base = translateOf(node);
    var left = parseFloat(cs.left);
    var top = parseFloat(cs.top);
    var absolute = (cs.position === 'absolute' || cs.position === 'fixed') && !isNaN(left) && !isNaN(top);
    if (!node.__nbTouchAction) node.__nbTouchAction = node.style.touchAction || '';
    node.style.touchAction = 'none';
    if (cs.position === 'static' && !absolute) node.style.position = 'relative';
    if (!node.style.zIndex || cs.zIndex === 'auto') node.style.zIndex = '9998';
    node.style.willChange = 'transform';
    drag = {
      node: node,
      id: ev.pointerId,
      startX: startX == null ? ev.clientX : startX,
      startY: startY == null ? ev.clientY : startY,
      baseX: base.x,
      baseY: base.y,
      rest: base.rest,
      absolute: absolute,
      baseLeft: isNaN(left) ? 0 : left,
      baseTop: isNaN(top) ? 0 : top,
      moved: 0
    };
    try { node.setPointerCapture(ev.pointerId); } catch (e) {}
    say('拖动中，松手落位');
  }

  function applyDrag(ev) {
    if (!drag) return;
    var dx = ev.clientX - drag.startX;
    var dy = ev.clientY - drag.startY;
    var travel = Math.abs(dx) + Math.abs(dy);
    if (travel > drag.moved) drag.moved = travel;
    drag.node.style.outline = '2px dashed #ffd54a';
    drag.node.style.outlineOffset = '2px';
    if (drag.absolute) {
      drag.node.style.left = (drag.baseLeft + dx) + 'px';
      drag.node.style.top = (drag.baseTop + dy) + 'px';
    } else {
      drag.node.style.transform = 'translate(' + (drag.baseX + dx) + 'px,' + (drag.baseY + dy) + 'px)' + (drag.rest ? ' ' + drag.rest : '');
    }
  }


  function stopDrag() {
    if (!drag) return;
    var node = drag.node;
    var moved = drag.moved;
    try { if (drag.id != null) node.releasePointerCapture(drag.id); } catch (e) {}
    drag = null;
    node.style.willChange = '';
    if (node.__nbBox) {
      node.style.outline = node.__nbBox.outline || '';
      node.style.outlineOffset = node.__nbBox.offset || '';
    }
    if (node === picked) {
      node.style.outline = '2px solid ' + ACC;
      node.style.outlineOffset = '-2px';
    }
    if (moved > 2) say('位置已更新，可以继续拖这个元素');
  }

  function on(key) {
    ensureHost();
    mode = !!key;
    if (mode) {
      document.addEventListener('pointerdown', onPointerDown, true);
      document.addEventListener('touchstart', onTouchStart, { passive: false, capture: true });
      document.addEventListener('touchmove', onTouchMove, { passive: false, capture: true });
      document.addEventListener('touchend', onTouchEnd, true);
      document.addEventListener('touchcancel', onTouchEnd, true);
      repaintAll();
      showBar();
      say('编辑模式已开启 · 点元素即可操作');
    } else {
      document.removeEventListener('pointerdown', onPointerDown, true);
      document.removeEventListener('touchstart', onTouchStart, true);
      document.removeEventListener('touchmove', onTouchMove, true);
      document.removeEventListener('touchend', onTouchEnd, true);
      document.removeEventListener('touchcancel', onTouchEnd, true);
      endPress();
      clearHold();
      if (picked && picked.__nbTA != null) {
        picked.style.touchAction = picked.__nbTA;
        picked.__nbTA = null;
      }
      unpaintAll();
      if (bar) bar.style.display = 'none';
      picked = null;
      say('编辑模式已关闭');
    }
    return mode;
  }

  function off() { return on(false); }

  function flash(node) {
    if (!node) return;
    var old = node.style.outline;
    var oldOffset = node.style.outlineOffset;
    node.style.outline = '2px solid #ffd54a';
    node.style.outlineOffset = '2px';
    setTimeout(function () {
      node.style.outline = old;
      node.style.outlineOffset = oldOffset;
    }, 900);
  }

  function walkNums(limit) {
    var out = [];
    var keys = [];
    try { keys = Object.keys(window); } catch (e) { keys = []; }
    for (var i = 0; i < keys.length; i++) {
      var k = keys[i];
      if (k.indexOf('webkit') === 0 || k === 'window' || k === 'self' || k === 'top' || k === 'parent' || k === 'frames') continue;
      var v;
      try { v = window[k]; } catch (e) { continue; }
      if (v == null) continue;
      var t = typeof v;
      if (t === 'number' && isFinite(v)) out.push({ path: k, value: v, kind: 'num', locked: !!lockedMap[k] });
      else if (t === 'string' && v.length > 0 && v.length < 60) out.push({ path: k, value: v, kind: 'str', locked: !!lockedMap[k] });
      else if (t === 'object' && v && !v.nodeType && !(v instanceof Node)) {
        var sub = [];
        try { sub = Object.keys(v).slice(0, 200); } catch (e) { sub = []; }
        for (var j = 0; j < sub.length; j++) {
          var sk = sub[j];
          var sv;
          try { sv = v[sk]; } catch (e) { continue; }
          if (sv == null) continue;
          var st = typeof sv;
          var path = k + '.' + sk;
          if (st === 'number' && isFinite(sv)) out.push({ path: path, value: sv, kind: 'num', locked: !!lockedMap[path] });
          else if (st === 'string' && sv.length > 0 && sv.length < 60) out.push({ path: path, value: sv, kind: 'str', locked: !!lockedMap[path] });
          if (out.length > (limit || 260)) break;
        }
      }
      if (out.length > (limit || 260)) break;
    }
    var storages = ['localStorage', 'sessionStorage'];
    for (var s = 0; s < storages.length; s++) {
      var name = storages[s];
      var store;
      try { store = window[name]; } catch (e) { continue; }
      if (!store) continue;
      for (var q = 0; q < store.length && q < 120; q++) {
        var key = store.key(q);
        var raw = store.getItem(key);
        if (raw == null) continue;
        var num = Number(raw);
        out.push({ path: name + '::' + key, value: isNaN(num) ? raw : num, kind: isNaN(num) ? 'str' : 'num', locked: !!lockedMap[name + '::' + key] });
        if (raw.length > 2 && (raw.charAt(0) === '{' || raw.charAt(0) === '[')) {
          try {
            var obj = JSON.parse(raw);
            collectJson(obj, name + '::' + key, out, 0);
          } catch (e) {}
        }
      }
    }
    return out;
  }

  function collectJson(obj, base, out, depth) {
    if (!obj || depth > 2) return;
    var keys = Object.keys(obj);
    for (var i = 0; i < keys.length && out.length < 400; i++) {
      var k = keys[i];
      var v = obj[k];
      var path = base + '.' + k;
      if (typeof v === 'number') out.push({ path: path, value: v, kind: 'num', locked: !!lockedMap[path] });
      else if (typeof v === 'string' && v.length < 60) out.push({ path: path, value: v, kind: 'str', locked: !!lockedMap[path] });
      else if (typeof v === 'boolean') out.push({ path: path, value: v, kind: 'bool', locked: false });
      else if (v && typeof v === 'object') collectJson(v, path, out, depth + 1);
    }
  }

  function resolve(path) {
    if (path.indexOf('localStorage::') === 0 || path.indexOf('sessionStorage::') === 0) {
      var parts = path.split('::');
      var store = window[parts[0]];
      var rest = parts[1];
      var dot = rest.indexOf('.');
      if (dot < 0) return { store: store, key: rest, deep: null };
      return { store: store, key: rest.slice(0, dot), deep: rest.slice(dot + 1) };
    }
    var segs = path.split('.');
    var holder = window;
    for (var i = 0; i < segs.length - 1; i++) {
      holder = holder[segs[i]];
      if (holder == null) return null;
    }
    return { holder: holder, key: segs[segs.length - 1] };
  }

  function readPath(path) {
    var r = resolve(path);
    if (!r) return null;
    if (r.store) {
      var raw = r.store.getItem(r.key);
      if (raw == null) return null;
      if (!r.deep) {
        var n = Number(raw);
        return isNaN(n) ? raw : n;
      }
      try {
        var obj = JSON.parse(raw);
        var segs = r.deep.split('.');
        for (var i = 0; i < segs.length; i++) obj = obj[segs[i]];
        return obj;
      } catch (e) { return null; }
    }
    try { return r.holder[r.key]; } catch (e) { return null; }
  }

  function writePath(path, value) {
    var r = resolve(path);
    if (!r) return false;
    if (r.store) {
      if (!r.deep) { r.store.setItem(r.key, String(value)); return true; }
      try {
        var obj = JSON.parse(r.store.getItem(r.key) || '{}');
        var segs = r.deep.split('.');
        var cur = obj;
        for (var i = 0; i < segs.length - 1; i++) {
          if (cur[segs[i]] == null) cur[segs[i]] = {};
          cur = cur[segs[i]];
        }
        cur[segs[segs.length - 1]] = value;
        r.store.setItem(r.key, JSON.stringify(obj));
        return true;
      } catch (e) { return false; }
    }
    try { r.holder[r.key] = value; return true; } catch (e) { return false; }
  }

  function swapNum(text, from, to) {
    var f = String(from), t = String(to), out = '', i = 0;
    if (!f) return text;
    while (i < text.length) {
      var k = text.indexOf(f, i);
      if (k < 0) { out += text.slice(i); break; }
      var before = k > 0 ? text.charAt(k - 1) : '';
      var after = text.charAt(k + f.length);
      if ((before === '' || !/[0-9.]/.test(before)) && (after === '' || !/[0-9.]/.test(after))) {
        out += text.slice(i, k) + t;
        i = k + f.length;
      } else {
        out += text.slice(i, k + 1);
        i = k + 1;
      }
    }
    return out;
  }

  function deepWrite(path, value) {
    var old = null;
    try { old = readPath(path); } catch (e) { old = null; }
    if (old === null || old === undefined) return { ok: false, err: '先 set 一次让这个值存在，再深写存档', keys: [] };
    if (String(old) === String(value)) return { ok: true, keys: [], old: old, value: value, note: '存档里已经是目标值' };
    var keys = [];
    var boxes = [window.localStorage, window.sessionStorage];
    for (var b = 0; b < boxes.length; b++) {
      var box = boxes[b];
      if (!box) continue;
      var total = 0;
      try { total = box.length; } catch (e) { total = 0; }
      for (var i = 0; i < total; i++) {
        var k = null;
        try { k = box.key(i); } catch (e) { k = null; }
        if (!k || k.indexOf('__nbbak_') === 0) continue;
        var v = null;
        try { v = box.getItem(k); } catch (e) { v = null; }
        if (v === null || v.length > 200000) continue;
        var nv = swapNum(v, old, value);
        if (nv === v) continue;
        try { box.setItem('__nbbak_' + k, v); } catch (e) {}
        try { box.setItem(k, nv); keys.push(k); } catch (e) {}
      }
    }
    return { ok: keys.length > 0, keys: keys, old: old, value: value };
  }

  function lockEntry(path) {
    for (var i = 0; i < locked.length; i++) if (locked[i].path === path) return locked[i];
    return null;
  }

  function applyLock(item) {
    if (!item) return false;
    if (item.store) return writePath(item.path, item.value);
    try { item.holder[item.key] = item.value; item.hits = (item.hits || 0) + 1; return true; } catch (e) { return false; }
  }

  function startLockTimer() {
    if (window.__nbLockTimer) return;
    window.__nbLockTimer = setInterval(function () {
      if (!locked.length) return;
      for (var i = 0; i < locked.length; i++) applyLock(locked[i]);
    }, 350);
  }

  function lockPath(path, value) {
    var r = resolve(path);
    if (!r) return false;
    var item = lockEntry(path);
    if (item) {
      item.value = value;
      applyLock(item);
      return true;
    }
    item = { path: path, value: value, holder: r.store ? null : r.holder, key: r.key, store: !!r.store, deep: r.deep || '', hits: 0 };
    locked.push(item);
    lockedMap[path] = true;
    applyLock(item);
    if (!r.store) {
      try {
        Object.defineProperty(r.holder, r.key, {
          configurable: true,
          enumerable: true,
          get: function () { return item.value; },
          set: function (next) {
            if (next === item.value) return;
            item.lastWrite = next;
          }
        });
        item.hook = true;
      } catch (e) { item.hook = false; }
    }
    startLockTimer();
    return true;
  }

  function unlockPath(path) {
    var item = lockEntry(path);
    if (!item) return false;
    if (item.hook && item.holder) {
      try {
        Object.defineProperty(item.holder, item.key, {
          configurable: true, enumerable: true, writable: true, value: item.value
        });
      } catch (e) {}
    }
    locked.splice(locked.indexOf(item), 1);
    delete lockedMap[path];
    if (!locked.length && window.__nbLockTimer) {
      clearInterval(window.__nbLockTimer);
      window.__nbLockTimer = null;
    }
    return true;
  }

  function lockList() {
    var out = [];
    for (var i = 0; i < locked.length; i++) {
      var it = locked[i];
      var now = null;
      try { now = readPath(it.path); } catch (e) { now = null; }
      out.push({ path: it.path, want: it.value, now: now, store: !!it.store, hook: !!it.hook, hits: it.hits || 0, ok: String(now) === String(it.value) });
    }
    return out;
  }

  function hookNet() {
    if (net.hookedFetch || !window.fetch) return;
    net.hookedFetch = true;
    var orig = window.fetch;
    window.fetch = function (input, init) {
      var url = typeof input === 'string' ? input : (input && input.url) || '';
      var opts = init || {};
      var rec = { id: ++net.seq, api: 'fetch', url: url, method: (opts.method || 'GET').toUpperCase(), body: typeof opts.body === 'string' ? opts.body : '', at: Date.now() };
      if (net.on) net.log.push(rec);
      var rule = matchRule(url);
      if (rule) {
        if (rule.body != null) { opts.body = rule.body; rec.body = rule.body; }
        if (rule.drop) { rec.status = '已拦截'; return Promise.resolve(new Response(rule.body || '', { status: 200, headers: { 'content-type': 'application/json' } })); }
      }
      if (net.drop) { rec.status = '已拦截'; return Promise.resolve(new Response('', { status: 200 })); }
      return orig.call(window, input, opts).then(function (res) {
        rec.status = res.status;
        if (rule && rule.replace != null) {
          return res.text().then(function (t) {
            rec.resp = t.slice(0, 4000);
            var changed = t.split(rule.find || '').join(rule.replace);
            rec.changed = changed.slice(0, 4000);
            return new Response(changed, { status: res.status, statusText: res.statusText, headers: res.headers });
          });
        }
        if (net.on) {
          res.clone().text().then(function (t) { rec.resp = t.slice(0, 4000); }).catch(function () {});
        }
        return res;
      });
    };
  }

  function hookXhr() {
    if (net.hookedXhr || !window.XMLHttpRequest) return;
    net.hookedXhr = true;
    var proto = XMLHttpRequest.prototype;
    var open = proto.open;
    var send = proto.send;
    proto.open = function (method, url) {
      this.__nb = { method: (method || 'GET').toUpperCase(), url: String(url || '') };
      return open.apply(this, arguments);
    };
    proto.send = function (body) {
      var rec = { id: ++net.seq, api: 'xhr', url: (this.__nb && this.__nb.url) || '', method: (this.__nb && this.__nb.method) || 'GET', body: typeof body === 'string' ? body : '', at: Date.now() };
      if (net.on) net.log.push(rec);
      if (net.drop) {
        rec.status = '已拦截';
        var self = this;
        Object.defineProperty(self, 'readyState', { configurable: true, get: function () { return 4; } });
        Object.defineProperty(self, 'status', { configurable: true, get: function () { return 200; } });
        Object.defineProperty(self, 'responseText', { configurable: true, get: function () { return ''; } });
        setTimeout(function () { try { self.onreadystatechange && self.onreadystatechange(); } catch (e) {} try { self.onload && self.onload(); } catch (e) {} }, 0);
        return;
      }
      var rule = matchRule((this.__nb && this.__nb.url) || '');
      if (rule && rule.body != null) body = rule.body;
      if (rule || net.on) {
        var xhr = this;
        xhr.addEventListener('readystatechange', function () {
          if (xhr.readyState !== 4) return;
          rec.status = xhr.status;
          try {
            var text = xhr.responseText || '';
            rec.resp = text.slice(0, 4000);
            if (rule && rule.replace != null && text.indexOf(rule.find || '') >= 0) {
              var changed = text.split(rule.find || '').join(rule.replace);
              rec.changed = changed.slice(0, 4000);
              Object.defineProperty(xhr, 'responseText', { configurable: true, get: function () { return changed; } });
              Object.defineProperty(xhr, 'response', { configurable: true, get: function () { return changed; } });
            }
          } catch (e) {}
        });
      }
      return send.apply(this, arguments.length ? [body] : []);
    };
  }

  function matchRule(url) {
    for (var i = 0; i < net.rules.length; i++) {
      var r = net.rules[i];
      if (!r || !r.key) continue;
      if (String(url).indexOf(r.key) >= 0) return r;
    }
    return null;
  }

  function replaceText(find, repl, scope) {
    if (!find) return 0;
    var count = 0;
    var target = scope === 'all' ? document.documentElement : (document.body || document.documentElement);
    var walker = document.createTreeWalker(target, NodeFilter.SHOW_TEXT, null, false);
    var nodes = [];
    while (walker.nextNode()) nodes.push(walker.currentNode);
    for (var i = 0; i < nodes.length; i++) {
      var n = nodes[i];
      if (host && host.contains(n)) continue;
      if (n.nodeValue && n.nodeValue.indexOf(find) >= 0) {
        n.nodeValue = n.nodeValue.split(find).join(repl);
        count++;
      }
    }
    return count;
  }

  function frameInfo() {
    var out = [];
    var all = document.querySelectorAll('iframe');
    for (var i = 0; i < all.length; i++) {
      out.push({ index: i, src: all[i].src || '', name: all[i].name || '' });
    }
    return out;
  }

  function evalCode(code) {
    try {
      var fn = new Function('return (' + code + ')');
      var r = fn();
      return JSON.stringify({ ok: true, value: typeof r === 'object' ? JSON.stringify(r) : String(r) });
    } catch (e) {
      try {
        var fn2 = new Function(code);
        var r2 = fn2();
        return JSON.stringify({ ok: true, value: typeof r2 === 'object' ? JSON.stringify(r2) : String(r2) });
      } catch (e2) {
        return JSON.stringify({ ok: false, err: String(e2 && e2.message || e2) });
      }
    }
  }

  function locate(args) {
    if (!args) return null;
    if (args.sel) {
      try {
        var n = document.querySelector(args.sel);
        if (n) return n;
      } catch (e) {}
    }
    if (args.text) {
      var want = String(args.text).trim();
      var all = document.querySelectorAll('body *');
      var exact = null;
      var partial = null;
      for (var i = 0; i < all.length; i++) {
        if (host && host.contains(all[i])) continue;
        var t = (all[i].textContent || '').replace(/\s+/g, ' ').trim();
        if (!t) continue;
        if (t === want && !exact) exact = all[i];
        else if (!partial && t.indexOf(want) >= 0) partial = all[i];
        if (exact) break;
      }
      return exact || partial;
    }
    return null;
  }

  function call(op, payload) {
    var args = {};
    try { args = payload ? JSON.parse(payload) : {}; } catch (e) { args = {}; }
    switch (op) {
      case 'ping':
        return JSON.stringify({ ok: true, version: V, mode: mode, net: net.on, log: net.log.length, locked: locked.length });
      case 'on':
        return JSON.stringify({ ok: true, mode: on(true) });
      case 'off':
        return JSON.stringify({ ok: true, mode: on(false) });
      case 'toggle':
        return JSON.stringify({ ok: true, mode: on(!mode) });
      case 'boxes':
        repaintAll();
        return JSON.stringify({ ok: true, count: outlines.length });
      case 'clearBoxes':
        unpaintAll();
        return JSON.stringify({ ok: true });
      case 'select':
        var node = null;
        try { node = args.sel ? document.querySelector(args.sel) : null; } catch (e) { node = null; }
        if (!node && args.text) {
          var all = document.querySelectorAll('*');
          for (var i = 0; i < all.length; i++) {
            if ((all[i].textContent || '').trim() === args.text.trim()) { node = all[i]; break; }
          }
        }
        select(node);
        return JSON.stringify({ ok: !!node, desc: node ? describe(node) : '' });
      case 'nums':
        var list = walkNums(args.limit || 260);
        return JSON.stringify({ ok: true, list: list });
      case 'get':
        var v = readPath(args.path || '');
        return JSON.stringify({ ok: v !== undefined && v !== null, value: v });
      case 'set':
        var okSet = writePath(args.path || '', args.value);
        return JSON.stringify({ ok: okSet, path: args.path, value: args.value });
      case 'lock':
        var okLock = lockPath(args.path || '', args.value);
        return JSON.stringify({ ok: okLock, path: args.path, value: args.value, watch: true });
      case 'unlock':
        return JSON.stringify({ ok: unlockPath(args.path || '') });
      case 'locks':
        return JSON.stringify({ ok: true, list: lockList() });
      case 'deep':
        return JSON.stringify(deepWrite(args.path || '', args.value));
      case 'replace':
        var n = replaceText(args.find || '', args.repl == null ? '' : args.repl, args.scope);
        return JSON.stringify({ ok: true, count: n });
      case 'setText':
        var target = locate(args);
        if (!target) return JSON.stringify({ ok: false, err: '没找到这个元素' });
        snapshot();
        if (args.html) target.innerHTML = args.value == null ? '' : args.value;
        else target.textContent = args.value == null ? '' : args.value;
        select(target);
        return JSON.stringify({ ok: true, desc: describe(target) });
      case 'remove':
        var victim = locate(args);
        if (!victim) return JSON.stringify({ ok: false, err: '没找到这个元素' });
        snapshot();
        var name = describe(victim);
        victim.remove();
        return JSON.stringify({ ok: true, desc: name });
      case 'text':
        if (!picked) return JSON.stringify({ ok: false, err: '先选中元素' });
        snapshot();
        picked.textContent = args.text == null ? '' : args.text;
        return JSON.stringify({ ok: true });
      case 'style':
        if (!picked) return JSON.stringify({ ok: false, err: '先选中元素' });
        snapshot();
        picked.style.setProperty(args.prop || 'color', args.value || '', 'important');
        return JSON.stringify({ ok: true });
      case 'del':
        if (!picked) return JSON.stringify({ ok: false, err: '先选中元素' });
        snapshot();
        picked.remove();
        picked = null;
        bar.style.display = 'none';
        return JSON.stringify({ ok: true });
      case 'html':
        return JSON.stringify({ ok: true, html: (document.body ? document.body.innerHTML : '').slice(0, args.max || 8000) });
      case 'eval':
        return evalCode(args.code || '');
      case 'net':
        net.on = args.on !== false;
        hookNet();
        hookXhr();
        return JSON.stringify({ ok: true, on: net.on });
      case 'netlog':
        return JSON.stringify({ ok: true, list: net.log.slice(-60) });
      case 'netclear':
        net.log = [];
        return JSON.stringify({ ok: true });
      case 'netdrop':
        net.drop = !!args.drop;
        hookNet();
        hookXhr();
        return JSON.stringify({ ok: true, drop: net.drop });
      case 'netrule':
        if (args.key) net.rules.push({ key: args.key, body: args.body, find: args.find, replace: args.replace });
        return JSON.stringify({ ok: true, rules: net.rules.length });
      case 'netrulesclear':
        net.rules = [];
        return JSON.stringify({ ok: true });
      case 'frames':
        return JSON.stringify({ ok: true, list: frameInfo() });
      case 'undo':
        if (!history.length) return JSON.stringify({ ok: false, err: '没有可撤销的改动' });
        var html = history.pop();
        try {
          document.open();
          document.write(html);
          document.close();
          return JSON.stringify({ ok: true });
        } catch (e) { return JSON.stringify({ ok: false, err: String(e) }); }
      case 'reset':
        setTimeout(function () { location.reload(); }, 60);
        return JSON.stringify({ ok: true });
      default:
        return JSON.stringify({ ok: false, err: '不认识的 op：' + op });
    }
  }

  window.NBEdit = {
    v: V,
    call: call,
    on: on,
    off: off,
    toggle: function () { return on(!mode); },
    active: function () { return mode; },
    destroy: function () {
      try { on(false); } catch (e) {}
      try { if (host && host.parentNode) host.parentNode.removeChild(host); } catch (e) {}
      host = null;
      root = null;
      bar = null;
      tip = null;
    }
  };
  try { console.log('[NBEdit] ready ' + V); } catch (e) {}
})();
