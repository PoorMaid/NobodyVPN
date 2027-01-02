(function () {
  const app = document.getElementById('app');
  const tabs = document.getElementById('tabs');
  const state = { game: 'g2048' };
  const games = [
    { id: 'g2048', name: '2048' },
    { id: 'snake', name: '贪吃蛇' },
    { id: 'break', name: '打砖块' },
    { id: 'memory', name: '记忆翻牌' },
    { id: 'guess', name: '猜数字' },
    { id: 'onestroke', name: '一笔画' },
    { id: 'web', name: '网页游戏' },
    { id: 'sites', name: '在线站点' }
  ];
  let cleanup = null;

  function el(tag, cls, text) {
    const node = document.createElement(tag);
    if (cls) node.className = cls;
    if (text != null) node.textContent = text;
    return node;
  }

  function bar(text) {
    const box = el('div', 'hud');
    const label = el('span', 'hud-text', text || '');
    box.appendChild(label);
    const again = el('button', 'btn small', '重新开始');
    again.addEventListener('click', function () { open(state.game); });
    box.appendChild(again);
    return box;
  }

  function grid(cols, rows) {
    const board = el('div', 'board');
    board.style.gridTemplateColumns = 'repeat(' + cols + ', 1fr)';
    board.style.gridTemplateRows = 'repeat(' + rows + ', 1fr)';
    return board;
  }

  function arrowPad(onDir) {
    const wrap = el('div', 'pad');
    const up = el('button', 'btn pad-btn pad-up', '▲');
    const left = el('button', 'btn pad-btn pad-left', '◀');
    const right = el('button', 'btn pad-btn pad-right', '▶');
    const down = el('button', 'btn pad-btn pad-down', '▼');
    const hole = el('div', 'pad-hole', '');
    up.setAttribute('aria-label', '上');
    left.setAttribute('aria-label', '左');
    right.setAttribute('aria-label', '右');
    down.setAttribute('aria-label', '下');
    up.addEventListener('click', function () { onDir(0); });
    left.addEventListener('click', function () { onDir(3); });
    down.addEventListener('click', function () { onDir(2); });
    right.addEventListener('click', function () { onDir(1); });
    wrap.appendChild(up);
    wrap.appendChild(left);
    wrap.appendChild(hole);
    wrap.appendChild(right);
    wrap.appendChild(down);
    return wrap;
  }

  function swipe(node, onDir) {
    let sx = 0, sy = 0;
    node.addEventListener('touchstart', function (e) {
      const t = e.touches[0];
      sx = t.clientX; sy = t.clientY;
    }, { passive: true });
    node.addEventListener('touchend', function (e) {
      const t = e.changedTouches[0];
      const dx = t.clientX - sx, dy = t.clientY - sy;
      if (Math.abs(dx) < 24 && Math.abs(dy) < 24) return;
      if (Math.abs(dx) > Math.abs(dy)) onDir(dx > 0 ? 1 : 3);
      else onDir(dy > 0 ? 2 : 0);
    }, { passive: true });
  }

  const saves = {
    read: function (key, fallback) {
      try {
        const raw = window.localStorage.getItem('nbgame_' + key);
        return raw ? JSON.parse(raw) : fallback;
      } catch (e) { return fallback; }
    },
    write: function (key, value) {
      try { window.localStorage.setItem('nbgame_' + key, JSON.stringify(value)); } catch (e) { }
    }
  };

  function mount2048() {
    const size = 4;
    let cells = saves.read('2048', null);
    if (!cells || cells.length !== size * size) cells = new Array(size * size).fill(0);
    let score = saves.read('2048s', 0);
    let dead = false;
    const board = grid(size, size);
    board.className = 'board board-2048';
    const tiles = [];
    for (let i = 0; i < size * size; i++) {
      const tile = el('div', 'tile', '');
      tiles.push(tile);
      board.appendChild(tile);
    }
    const scoreView = el('div', 'score', '');
    function paint() {
      for (let i = 0; i < tiles.length; i++) {
        const value = cells[i];
        const tile = tiles[i];
        tile.textContent = value ? String(value) : '';
        tile.className = 'tile' + (value ? ' t' + Math.min(11, Math.log2(value)) : '');
      }
      scoreView.textContent = '得分 ' + score + (dead ? ' · 已结束' : '');
    }
    function spawn() {
      const empty = [];
      for (let i = 0; i < cells.length; i++) if (!cells[i]) empty.push(i);
      if (!empty.length) return false;
      const at = empty[Math.floor(Math.random() * empty.length)];
      cells[at] = Math.random() < 0.9 ? 2 : 4;
      return true;
    }
    function lines(dir) {
      const out = [];
      for (let i = 0; i < size; i++) {
        const line = [];
        for (let j = 0; j < size; j++) {
          let r, c;
          if (dir === 0) { r = j; c = i; }
          else if (dir === 1) { r = i; c = size - 1 - j; }
          else if (dir === 2) { r = size - 1 - j; c = i; }
          else { r = i; c = j; }
          line.push(r * size + c);
        }
        out.push(line);
      }
      return out;
    }
    function move(dir) {
      if (dead) return;
      const rows = lines(dir);
      let moved = false;
      for (const line of rows) {
        const values = line.map(function (idx) { return cells[idx]; }).filter(function (v) { return v > 0; });
        const merged = [];
        for (let i = 0; i < values.length; i++) {
          if (i + 1 < values.length && values[i] === values[i + 1]) {
            merged.push(values[i] * 2);
            score += values[i] * 2;
            i++;
            moved = true;
          } else {
            merged.push(values[i]);
          }
        }
        while (merged.length < size) merged.push(0);
        for (let i = 0; i < size; i++) {
          const idx = line[i];
          if (cells[idx] !== merged[i]) moved = true;
          cells[idx] = merged[i];
        }
      }
      if (moved) {
        spawn();
        saves.write('2048', cells);
        saves.write('2048s', score);
        paint();
        if (!canMove()) {
          dead = true;
          paint();
        }
      }
    }
    function canMove() {
      for (let i = 0; i < cells.length; i++) if (!cells[i]) return true;
      for (let r = 0; r < size; r++) {
        for (let c = 0; c < size; c++) {
          const v = cells[r * size + c];
          if (c + 1 < size && cells[r * size + c + 1] === v) return true;
          if (r + 1 < size && cells[(r + 1) * size + c] === v) return true;
        }
      }
      return false;
    }
    if (!cells.some(function (v) { return v > 0; })) spawn();
    paint();
    app.appendChild(scoreView);
    app.appendChild(board);
    app.appendChild(arrowPad(move));
    swipe(board, move);
    const onKey = function (e) {
      const map = { ArrowUp: 0, ArrowRight: 1, ArrowDown: 2, ArrowLeft: 3, w: 0, d: 1, s: 2, a: 3 };
      if (map[e.key] != null) { e.preventDefault(); move(map[e.key]); }
    };
    document.addEventListener('keydown', onKey);
    cleanup = function () { document.removeEventListener('keydown', onKey); };
  }

  function mountSnake() {
    const cols = 16, rows = 16;
    let snake = [{ x: 4, y: 8 }, { x: 3, y: 8 }, { x: 2, y: 8 }];
    let dir = 1, food = { x: 10, y: 8 }, timer = null, score = 0, over = false;
    const board = grid(cols, rows);
    board.className = 'board board-snake';
    const view = el('canvas', 'canvas');
    board.appendChild(view);
    const scoreView = el('div', 'score', '');
    function paint() {
      const width = board.clientWidth || 320;
      const cell = Math.floor(width / cols);
      view.width = cell * cols;
      view.height = cell * rows;
      const ctx = view.getContext('2d');
      ctx.fillStyle = '#12161d';
      ctx.fillRect(0, 0, view.width, view.height);
      ctx.fillStyle = '#2b3440';
      for (let i = 0; i < snake.length; i++) {
        ctx.fillRect(snake[i].x * cell + 1, snake[i].y * cell + 1, cell - 2, cell - 2);
      }
      ctx.fillStyle = '#e6a23c';
      ctx.fillRect(food.x * cell + 1, food.y * cell + 1, cell - 2, cell - 2);
      scoreView.textContent = '长度 ' + snake.length + ' · 得分 ' + score + (over ? ' · 已结束' : '');
    }
    function place() {
      let x, y, tries = 0;
      do {
        x = Math.floor(Math.random() * cols);
        y = Math.floor(Math.random() * rows);
        tries++;
      } while (tries < 400 && snake.some(function (p) { return p.x === x && p.y === y; }));
      food = { x: x, y: y };
    }
    function step() {
      if (over) return;
      const head = { x: snake[0].x, y: snake[0].y };
      if (dir === 0) head.y--;
      if (dir === 1) head.x++;
      if (dir === 2) head.y++;
      if (dir === 3) head.x--;
      if (head.x < 0 || head.y < 0 || head.x >= cols || head.y >= rows ||
        snake.some(function (p) { return p.x === head.x && p.y === head.y; })) {
        over = true;
        paint();
        return;
      }
      snake.unshift(head);
      if (head.x === food.x && head.y === food.y) {
        score += 10;
        place();
      } else {
        snake.pop();
      }
      paint();
    }
    function turn(next) {
      if ((dir + 2) % 4 === next) return;
      if (over) return;
      dir = next;
    }
    paint();
    app.appendChild(scoreView);
    app.appendChild(board);
    app.appendChild(arrowPad(turn));
    swipe(board, turn);
    timer = setInterval(step, 150);
    cleanup = function () { clearInterval(timer); };
    window.addEventListener('resize', paint);
  }

  function mountBreak() {
    const board = el('div', 'board board-break');
    const view = el('canvas', 'canvas');
    board.appendChild(view);
    const scoreView = el('div', 'score', '');
    let paddle = 0.42, ball = { x: 0.5, y: 0.8, vx: 0.005, vy: -0.007 };
    let bricks = [], score = 0, over = false, win = false, raf = 0;
    function reset() {
      bricks = [];
      for (let r = 0; r < 5; r++) {
        for (let c = 0; c < 6; c++) {
          bricks.push({ x: c / 6, y: 0.06 + r * 0.045, w: 1 / 6 - 0.008, h: 0.032, alive: true, row: r });
        }
      }
    }
    function paint() {
      const width = board.clientWidth || 320;
      view.width = width;
      view.height = Math.floor(width * 0.75);
      const ctx = view.getContext('2d');
      const w = view.width, h = view.height;
      ctx.fillStyle = '#12161d';
      ctx.fillRect(0, 0, w, h);
      const colors = ['#3a4250', '#4d6a8a', '#7f9ec4', '#b3c9e6', '#e6c46a'];
      for (const brick of bricks) {
        if (!brick.alive) continue;
        ctx.fillStyle = colors[brick.row % colors.length];
        ctx.fillRect(brick.x * w, brick.y * h, brick.w * w, brick.h * h);
      }
      ctx.fillStyle = '#e8eaed';
      ctx.fillRect(paddle * w, h - 16, 64, 8);
      ctx.beginPath();
      ctx.arc(ball.x * w, ball.y * h, 5, 0, Math.PI * 2);
      ctx.fillStyle = '#f2a03d';
      ctx.fill();
      scoreView.textContent = '得分 ' + score + (win ? ' · 通关' : over ? ' · 已结束' : '');
    }
    function loop() {
      if (over || win) return;
      ball.x += ball.vx;
      ball.y += ball.vy;
      if (ball.x < 0.01) { ball.x = 0.01; ball.vx = Math.abs(ball.vx); }
      if (ball.x > 0.99) { ball.x = 0.99; ball.vx = -Math.abs(ball.vx); }
      if (ball.y < 0.01) { ball.y = 0.01; ball.vy = Math.abs(ball.vy); }
      if (ball.y > 0.93 && ball.y < 0.97 && ball.x > paddle - 0.02 && ball.x < paddle + 0.22) {
        ball.vy = -Math.abs(ball.vy);
        ball.vx += (ball.x - (paddle + 0.1)) * 0.02;
        score += 1;
      }
      if (ball.y > 1.02) {
        over = true;
        paint();
        return;
      }
      for (const brick of bricks) {
        if (!brick.alive) continue;
        if (ball.x > brick.x && ball.x < brick.x + brick.w && ball.y > brick.y && ball.y < brick.y + brick.h) {
          brick.alive = false;
          score += 5;
          ball.vy = -ball.vy;
          break;
        }
      }
      if (!bricks.some(function (b) { return b.alive; })) {
        win = true;
        paint();
        return;
      }
      paint();
      raf = requestAnimationFrame(loop);
    }
    board.addEventListener('touchmove', function (e) {
      const rect = board.getBoundingClientRect();
      const ratio = (e.touches[0].clientX - rect.left) / rect.width;
      paddle = Math.max(0, Math.min(0.78, ratio - 0.1));
      e.preventDefault();
    }, { passive: false });
    board.addEventListener('click', function (e) {
      const rect = board.getBoundingClientRect();
      const ratio = (e.clientX - rect.left) / rect.width;
      paddle = Math.max(0, Math.min(0.78, ratio - 0.1));
    });
    reset();
    paint();
    app.appendChild(scoreView);
    app.appendChild(board);
    const tip = el('div', 'tip', '手指在画板左右滑动控制挡板');
    app.appendChild(tip);
    raf = requestAnimationFrame(loop);
    cleanup = function () { cancelAnimationFrame(raf); };
  }

  function mountMemory() {
    const symbols = ['🦎', '🍀', '🌙', '⚡', '🎧', '🎲', '🪐', '🔥'];
    const cards = symbols.concat(symbols).map(function (s) { return { s: s, open: false, done: false }; });
    for (let i = cards.length - 1; i > 0; i--) {
      const j = Math.floor(Math.random() * (i + 1));
      const t = cards[i]; cards[i] = cards[j]; cards[j] = t;
    }
    let first = -1, lock = false, pairs = 0, moves = 0;
    const board = grid(4, 4);
    board.className = 'board board-memory';
    const scoreView = el('div', 'score', '');
    const views = [];
    for (let i = 0; i < cards.length; i++) {
      const face = el('div', 'memo', '?');
      face.addEventListener('click', function () { flip(i); });
      views.push(face);
      board.appendChild(face);
    }
    function paint() {
      for (let i = 0; i < cards.length; i++) {
        const card = cards[i];
        const face = views[i];
        face.textContent = card.open || card.done ? card.s : '?';
        face.className = 'memo' + (card.done ? ' done' : card.open ? ' open' : '');
      }
      scoreView.textContent = '配对 ' + pairs + '/8 · 步数 ' + moves;
    }
    function flip(index) {
      if (lock) return;
      const card = cards[index];
      if (card.open || card.done) return;
      card.open = true;
      paint();
      if (first < 0) {
        first = index;
        return;
      }
      moves++;
      if (cards[first].s === card.s) {
        cards[first].done = true;
        card.done = true;
        first = -1;
        pairs++;
        paint();
        return;
      }
      lock = true;
      setTimeout(function () {
        cards[first].open = false;
        card.open = false;
        first = -1;
        lock = false;
        paint();
      }, 620);
    }
    paint();
    app.appendChild(scoreView);
    app.appendChild(board);
  }

  function mountGuess() {
    const saved = saves.read('guess', null);
    let answer = saved && saved.answer ? saved.answer : Math.floor(Math.random() * 900) + 100;
    let tries = saved && saved.tries ? saved.tries : 0;
    let history = saved && saved.history ? saved.history : [];
    const scoreView = el('div', 'score', '');
    const input = el('input', 'input');
    input.type = 'number';
    input.placeholder = '输入 100 到 999 之间的数';
    const go = el('button', 'btn', '猜一下');
    const list = el('div', 'history', '');
    function paint() {
      scoreView.textContent = '已经猜了 ' + tries + ' 次' + (history.length ? ' · 最近：' + history.slice(-3).join(' / ') : '');
      list.textContent = history.join('　');
    }
    function submit() {
      const value = parseInt(input.value, 10);
      if (!value || value < 100 || value > 999) {
        scoreView.textContent = '请输入 100 到 999 的整数';
        return;
      }
      tries++;
      if (value === answer) {
        history.push(value + ' 中了');
        scoreView.textContent = '第 ' + tries + ' 次猜中，答案就是 ' + answer + '。已换新题';
        saves.write('guess', { answer: 0, tries: 0, history: [] });
        answer = Math.floor(Math.random() * 900) + 100;
        tries = 0;
        history = [];
      } else {
        history.push(value + (value > answer ? ' 偏大' : ' 偏小'));
        saves.write('guess', { answer: answer, tries: tries, history: history.slice(-12) });
        scoreView.textContent = (value > answer ? '偏大' : '偏小') + '，再试试';
      }
      input.value = '';
      paint();
    }
    go.addEventListener('click', submit);
    input.addEventListener('keydown', function (e) { if (e.key === 'Enter') submit(); });
    paint();
    app.appendChild(scoreView);
    app.appendChild(input);
    app.appendChild(go);
    app.appendChild(list);
  }

  function mountOnestroke() {
    const levels = [
      { title: '方框 · 四个点，一笔走完四条边',
        points: [[0, 0], [1, 0], [1, 1], [0, 1]],
        edges: [[0, 1], [1, 2], [2, 3], [3, 0]] },
      { title: '小屋 · 两条竖边任选一头起笔',
        points: [[0, 1], [1, 1], [1, 0.32], [0, 0.32], [0.5, 0.02]],
        edges: [[0, 1], [1, 2], [2, 3], [3, 0], [2, 4], [3, 4]] },
      { title: '日字 · 六个点，七条边',
        points: [[0, 0], [1, 0], [0, 0.5], [1, 0.5], [0, 1], [1, 1]],
        edges: [[0, 1], [0, 2], [1, 3], [2, 3], [2, 4], [3, 5], [4, 5]] },
      { title: '五角 · 五边形套五角星，十笔一笔',
        points: [[0.5, 0], [0.98, 0.35], [0.8, 0.95], [0.2, 0.95], [0.02, 0.35]],
        edges: [[0, 1], [1, 2], [2, 3], [3, 4], [4, 0], [0, 2], [2, 4], [4, 1], [1, 3], [3, 0]] },
      { title: '六芒 · 两个三角形加外环，十二笔',
        points: [[0.5, 0], [0.93, 0.25], [0.93, 0.75], [0.5, 1], [0.07, 0.75], [0.07, 0.25]],
        edges: [[0, 1], [1, 2], [2, 3], [3, 4], [4, 5], [5, 0], [0, 2], [2, 4], [4, 0], [1, 3], [3, 5], [5, 1]] }
    ];
    let level = Math.max(0, Math.min(levels.length - 1, saves.read('onestroke', 0) || 0));
    const wrap = el('div', 'board board-onestroke');
    const canvas = el('canvas', 'canvas');
    wrap.appendChild(canvas);
    const hud = el('div', 'hud-text', '');
    app.appendChild(hud);
    app.appendChild(wrap);
    const ctx = canvas.getContext('2d');
    let path = [];
    let used = {};
    let solved = false;
    let scaleSize = 0;

    function levelData() { return levels[level]; }

    function reset(keepLevel) {
      path = [];
      used = {};
      solved = false;
      if (!keepLevel) { }
      draw();
      paintHud();
    }

    function size() {
      const rect = wrap.getBoundingClientRect();
      const side = Math.max(200, Math.min(rect.width - 12, 460));
      const dpr = window.devicePixelRatio || 1;
      canvas.width = Math.round(side * dpr);
      canvas.height = Math.round(side * dpr);
      canvas.style.height = side + 'px';
      scaleSize = side;
      ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
      draw();
    }

    function point(node) {
      const pad = 26;
      return { x: pad + node[0] * (scaleSize - pad * 2), y: pad + node[1] * (scaleSize - pad * 2) };
    }

    function draw() {
      if (!scaleSize) return;
      ctx.clearRect(0, 0, scaleSize, scaleSize);
      const data = levelData();
      ctx.lineCap = 'round';
      ctx.lineWidth = 6;
      for (let i = 0; i < data.edges.length; i++) {
        const a = point(data.points[data.edges[i][0]]);
        const b = point(data.points[data.edges[i][1]]);
        ctx.strokeStyle = used[i] ? '#e6a23c' : '#2b3440';
        ctx.beginPath();
        ctx.moveTo(a.x, a.y);
        ctx.lineTo(b.x, b.y);
        ctx.stroke();
      }
      for (let i = 0; i < data.points.length; i++) {
        const p = point(data.points[i]);
        const touched = path.indexOf(i) >= 0;
        ctx.beginPath();
        ctx.arc(p.x, p.y, touched ? 9 : 7, 0, Math.PI * 2);
        ctx.fillStyle = touched ? '#f0b45a' : '#3c4655';
        ctx.fill();
        ctx.lineWidth = 2;
        ctx.strokeStyle = '#151a21';
        ctx.stroke();
      }
    }

    function paintHud() {
      const data = levelData();
      const total = data.edges.length;
      let count = 0;
      for (const key in used) if (used[key]) count++;
      hud.textContent = '第 ' + (level + 1) + ' 关 · 已画 ' + count + ' / ' + total + ' 笔' +
        (solved ? ' · 已完成' : '') + '　' + data.title;
    }

    function nearest(x, y) {
      const data = levelData();
      const limit = Math.max(22, scaleSize * 0.09);
      let best = -1;
      let bestDist = limit;
      for (let i = 0; i < data.points.length; i++) {
        const p = point(data.points[i]);
        const dist = Math.hypot(p.x - x, p.y - y);
        if (dist <= bestDist) { best = i; bestDist = dist; }
      }
      return best;
    }

    function touchAt(x, y) {
      if (solved) return;
      const data = levelData();
      const target = nearest(x, y);
      if (target < 0) return;
      if (path.length === 0) {
        path = [target];
        draw();
        paintHud();
        return;
      }
      const last = path[path.length - 1];
      if (last === target) return;
      for (let i = 0; i < data.edges.length; i++) {
        if (used[i]) continue;
        const e = data.edges[i];
        if ((e[0] === last && e[1] === target) || (e[1] === last && e[0] === target)) {
          used[i] = true;
          path.push(target);
          draw();
          checkDone();
          paintHud();
          return;
        }
      }
    }

    function checkDone() {
      const data = levelData();
      for (let i = 0; i < data.edges.length; i++) if (!used[i]) return;
      solved = true;
      saves.write('onestroke', Math.min(levels.length - 1, level + 1));
      paintHud();
      const next = el('button', 'btn', level + 1 < levels.length ? '下一关' : '再从第一关开始');
      next.style.marginTop = '12px';
      next.addEventListener('click', function () {
        level = level + 1 < levels.length ? level + 1 : 0;
        saves.write('onestroke', level);
        reset(true);
        next.remove();
        size();
      });
      app.appendChild(next);
    }

    function coords(event) {
      const rect = canvas.getBoundingClientRect();
      const touch = event.touches && event.touches[0] ? event.touches[0] : event;
      return { x: touch.clientX - rect.left, y: touch.clientY - rect.top };
    }

    canvas.addEventListener('touchstart', function (e) {
      e.preventDefault();
      const p = coords(e);
      touchAt(p.x, p.y);
    }, { passive: false });
    canvas.addEventListener('touchmove', function (e) {
      e.preventDefault();
      const p = coords(e);
      touchAt(p.x, p.y);
    }, { passive: false });
    canvas.addEventListener('mousedown', function (e) {
      const p = coords(e);
      touchAt(p.x, p.y);
    });
    canvas.addEventListener('mousemove', function (e) {
      if (e.buttons !== 1) return;
      const p = coords(e);
      touchAt(p.x, p.y);
    });
    window.addEventListener('resize', size);
    cleanup = function () {
      window.removeEventListener('resize', size);
    };
    reset(true);
    requestAnimationFrame(size);
    size();
  }

  function openSite(url) {
    try {
      if (window.NBApps && window.NBApps.open) { window.NBApps.open(url); return; }
    } catch (e) { }
    try { window.open(url, '_blank'); } catch (e) { }
  }

  function mountSites() {
    const wrap = el('div', 'wrap');
    app.appendChild(wrap);
    const tip = el('div', 'tip', '这些都是别人家的免费网页游戏站，免登录直接玩；点一下由本应用的内置浏览器打开，游戏本身在对方站点运行');
    wrap.appendChild(tip);
    const list = el('div', 'sites');
    wrap.appendChild(list);
    const loading = el('div', 'tip', '正在读取站点清单…');
    wrap.appendChild(loading);

    function paint(groups, from) {
      list.innerHTML = '';
      const head = el('div', 'tip', '清单来源：' + from + ' · 共 ' + count(groups) + ' 个站点');
      list.appendChild(head);
      for (let i = 0; i < groups.length; i++) {
        const group = groups[i];
        list.appendChild(el('div', 'site-group', group.name));
        const items = group.sites || [];
        for (let j = 0; j < items.length; j++) {
          const site = items[j];
          const card = el('button', 'site-card');
          card.appendChild(el('div', 'site-name', site.name));
          card.appendChild(el('div', 'site-desc', (site.desc || '') + '\n' + site.url));
          card.addEventListener('click', function () { openSite(site.url); });
          list.appendChild(card);
        }
      }
    }

    function count(groups) {
      let total = 0;
      for (let i = 0; i < groups.length; i++) total += (groups[i].sites || []).length;
      return total;
    }

    function fromBridge() {
      try {
        if (window.NBApps && window.NBApps.sites) {
          const raw = window.NBApps.sites();
          const data = JSON.parse(raw);
          if (data && data.groups && data.groups.length) {
            return { groups: data.groups, from: data.source === 'online' ? '在线清单' : '内置清单' };
          }
        }
      } catch (e) { }
      return null;
    }

    function fromRemote() {
      const url = 'https://poormaid.github.io/NobodyVPN/data/games-sites.json';
      return fetch(url, { cache: 'no-store' }).then(function (r) {
        if (!r.ok) throw new Error('HTTP ' + r.status);
        return r.json();
      }).then(function (data) {
        if (data && data.groups && data.groups.length) return { groups: data.groups, from: '在线清单' };
        throw new Error('清单为空');
      });
    }

    function fromBundled() {
      return fetch('sites.json').then(function (r) { return r.json(); }).then(function (data) {
        return { groups: data.groups || [], from: '内置清单' };
      });
    }

    const bridge = fromBridge();
    if (bridge) {
      if (loading.parentNode) loading.remove();
      paint(bridge.groups, bridge.from);
      return;
    }
    fromRemote().then(function (data) {
      if (loading.parentNode) loading.remove();
      paint(data.groups, data.from);
    }).catch(function (remoteError) {
      fromBundled().then(function (data) {
        if (loading.parentNode) loading.remove();
        paint(data.groups, data.from + '（在线清单拉取失败：' + (remoteError && remoteError.message ? remoteError.message : remoteError) + '）');
      }).catch(function (e) {
        loading.textContent = '读取站点清单失败：' + (e && e.message ? e.message : e);
      });
    });
  }

  const SITE_BASE = 'https://1phone.cc.cd/game/';
  const SITE_GAMES = [
    { file: 'beatline.html', name: '律动轨道', desc: '真实音乐节奏版 · 多源曲库整首取歌 · 现场生成谱面' },
    { file: 'brickwall.html', name: '弹球破阵', desc: '霓虹矩阵打砖块 · 挡板接球打光整屏' },
    { file: 'coremerge.html', name: '星核合成', desc: '同阶星核合并升级 · 撑到最高阶' },
    { file: 'echotower.html', name: '回响之塔', desc: '逐层登塔 · 回声记住你的每一步' },
    { file: 'lightpath.html', name: '光影迷宫', desc: '用光划出路径 · 避开暗格走到出口' },
    { file: 'metroext.html', name: '地铁逃生 2D', desc: '撤离行动 · 收集物资后从闸门脱身' },
    { file: 'neonrush.html', name: '霓虹疾行', desc: '无尽跑酷 · 快慢档位自己选' },
    { file: 'skyclimb.html', name: '跃迁攀登', desc: '云塔逐层向上 · 错一步重来' },
    { file: 'stackfall.html', name: '坠星方块', desc: '二十关战役 · 堆叠决定生死' },
    { file: 'starfort.html', name: '深空方舟', desc: '防御阵线 · 摆炮位挡满屏来袭' },
    { file: 'starleap.html', name: '星海跃迁', desc: '星点之间连续跳跃' },
    { file: 'starsurv.html', name: '星蚀幸存者', desc: '四选一升级越打越强' },
    { file: 'starweave.html', name: '绘星者', desc: '连星成图 · 笔断即重画' },
    { file: 'timescar.html', name: '时痕', desc: '时间裂痕 · 回溯才能通关' }
  ];

  function mountWeb() {
    const head = el('div', 'tip', '网页游戏 · 在线版跟官网同步更新，本地版离线也能开局');
    app.appendChild(head);
    const list = el('div', 'sites');
    for (const item of SITE_GAMES) {
      const card = el('div', 'site-card');
      const name = el('div', 'site-name', item.name);
      const desc = el('div', 'site-desc', item.desc);
      const group = el('div', 'site-group');
      const online = el('button', 'btn small', '在线最新');
      online.addEventListener('click', function () {
        if (window.NBApps && NBApps.open) NBApps.open(SITE_BASE + item.file);
        else location.href = SITE_BASE + item.file;
      });
      const local = el('button', 'btn small', '本地版');
      local.addEventListener('click', function () {
        location.href = '/assets/games/site/' + item.file;
      });
      group.appendChild(online);
      group.appendChild(local);
      card.appendChild(name);
      card.appendChild(desc);
      card.appendChild(group);
      list.appendChild(card);
    }
    app.appendChild(list);
  }

  const registry = {
    'g2048': mount2048,
    snake: mountSnake,
    break: mountBreak,
    memory: mountMemory,
    guess: mountGuess,
    onestroke: mountOnestroke,
    web: mountWeb,
    sites: mountSites
  };

  const titles = {
    'g2048': '2048 · 滑动合并方块，保存最高分',
    snake: '贪吃蛇 · 吃满整块屏为止',
    break: '打砖块 · 挡板接住球，打光砖块',
    memory: '记忆翻牌 · 找出全部 8 对',
    guess: '猜数字 · 100 到 999 里猜出答案',
    onestroke: '一笔画 · 每条边只走一次，画完即通关',
    web: '网页游戏 · 官网在线版与本地离线版都在这里',
    sites: '在线站点 · 免登录网页游戏站，点开即玩'
  };

  function open(id) {
    state.game = id;
    if (cleanup) { cleanup(); cleanup = null; }
    app.innerHTML = '';
    for (const tab of tabs.children) {
      tab.className = tab.dataset.id === id ? 'tab active' : 'tab';
    }
    const title = el('div', 'tip', titles[id] || '');
    app.appendChild(title);
    app.appendChild(bar(''));
    registry[id]();
  }

  for (const game of games) {
    const tab = el('button', 'tab', game.name);
    tab.dataset.id = game.id;
    tab.addEventListener('click', function () { open(game.id); });
    tabs.appendChild(tab);
  }

  open('g2048');
})();
