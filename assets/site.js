(function () {
  var TURNS = [1,3,5,6,7,8,9,11,12,13,14,16,18,18,21,23,24,24,24,24,25,26,27,27,27,29,30,31,31,31,31,31,31,31,32,33,34,34,35,36,41,41,41,42,42,42,44,45,46,46,48,48,48,49,50,51,54,54,55,55,55,57,59,59,65,65,66,66,67,67,67,68,69,71,71,72,73,74,76,77,77,77,77];
  var NAMES = ["Admire Vega","Agnes Digital","Agnes Digital (Fanatic♡Jiangshi)","Agnes Tachyon","Air Groove","Air Groove (Quercus Civilis)","Air Shakur","Aston Machan","Bamboo Memory","Biwa Hayahide","Biwa Hayahide (Rouge Caroler)","Copano Rickey","Curren Chan","Curren Chan (Ma Chérie of the New Moon)","Daiichi Ruby","Daitaku Helios","Daiwa Scarlet","Daiwa Scarlet (Nuit Étoilée de Scarlet)","Eishin Flash","Eishin Flash (Precise Chocolatier)","El Condor Pasa","El Condor Pasa (Kukulkan Warrior)","Fine Motion","Fine Motion (Titania)","Fuji Kiseki","Fuji Kiseki (Succès Étoilé)","Gold City (Authentic / 1928)","Gold City (Autumn Cosmos)","Gold Ship","Gold Ship (RUN! RUIN! LAUNCHER!)","Grass Wonder","Grass Wonder (Saintly Jade Cleric)","Haru Urara","Haru Urara (New Year ♪ New Urara!)","Hishi Akebono","Hishi Amazon","Hokko Tarumae","Inari One","Inari One (Golden Dream)","Ines Fujin","Ines Fujin (Melt Your Heart)","Kawakami Princess","King Halo","King Halo (Cheerleader in Noble White)","Kitasan Black","Kitasan Black (Crane's Ambition)","Manhattan Cafe","Maruzensky (Formula R)","Maruzensky (Hot☆Summer Night)","Matikanefukukitaru","Matikanefukukitaru (Lucky Tidings)","Matikanetannhauser","Mayano Top Gun","Mayano Top Gun (Sunlight Bouquet)","Meisho Doto","Meisho Doto (Dot-o'-Lantern)","Mejiro Ardan","Mejiro Bright","Mejiro Dober","Mejiro Dober (Sapphire Sojourn)","Mejiro McQueen (End of the Skies)","Mejiro McQueen (Fair Lady of the Waves)","Mejiro McQueen (Frontline Elegance)","Mejiro Palmer","Mejiro Ryan","Mejiro Ryan (Marguerite Latte)","Mihono Bourbon","Mihono Bourbon (CODE: ICING)","Mr. C.B.","Nakayama Festa","Narita Brian","Narita Brian (Ravenous Wolf)","Narita Taishin","Narita Taishin (Difference Engineer)","Nice Nature","Nice Nature (Run & Win)","Nishino Flower","Oguri Cap","Oguri Cap (Ashen Miracle)","Rice Shower","Rice Shower (Vampire Makeover!)","Sakura Bakushin O","Sakura Chiyono O","Satono Diamond","Satono Diamond (Jade's Prosperity)","Seeking the Pearl","Seiun Sky","Seiun Sky (Soirée des Chatons)","Shinko Windy","Silence Suzuka","Smart Falcon","Smart Falcon (Twilight Triumph)","Special Week","Special Week (Hopp'n♪Happy Heart)","Special Week (Ruler of Japan)","Super Creek","Super Creek (Chiffon-Wrapped Mummy)","Sweep Tosho","Symboli Kris S","Symboli Rudolf (Archer by Moonlight)","Symboli Rudolf (Emperor's Path)","T.M. Opera O (New Year, Same Radiance!)","T.M. Opera O (O Sole Suo!)","Taiki Shuttle","Taiki Shuttle (Bubblegum☆Memories)","Tamamo Cross","Tamamo Cross (Raging Thunder)","Tokai Teio","Tokai Teio (Beyond the Horizon)","Tosen Jordan","Twin Turbo","Vodka","Vodka (Fiery Aqua Vitae)","Winning Ticket (Dream Deliverer)","Winning Ticket (Get to Winning!)","Wonder Acute","Yaeno Muteki","Yamanin Zephyr","Yukino Bijin","Zenno Rob Roy"];

  // Theme switch. The choice stays on this device.
  var page = document.documentElement, sw = document.querySelector('.theme');
  if (sw && page.setTheme) {
    var isLight = function () { return page.dataset.theme === 'light'; };
    sw.setAttribute('aria-checked', isLight());
    sw.addEventListener('click', function () {
      page.setTheme(!isLight());
      sw.setAttribute('aria-checked', isLight());
      try { localStorage.setItem('uma-auto-plus-theme', isLight() ? 'light' : 'dark'); } catch (e) {}
    });
  }

  // Trainee finder
  var box = document.querySelector('[data-finder]');
  if (box) {
    var input = box.querySelector('input'), hits = box.querySelector('[data-hits]');
    var plain = function (s) { return s.normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLowerCase(); };
    var show = function () {
      var v = plain(input.value.trim());
      hits.textContent = '';
      var found = NAMES.filter(function (n) { return plain(n).indexOf(v) > -1; });
      found.slice(0, 5).forEach(function (n) {
        var m = n.match(/^(.*?) \((.*)\)$/), li = document.createElement('li'), b = document.createElement('b');
        b.textContent = m ? m[1] : n;
        li.appendChild(b);
        li.appendChild(document.createTextNode((m ? m[2] + ', ' : '') + '5 builds'));
        hits.appendChild(li);
      });
      if (found.length !== 0 && found.length <= 5) return;
      var end = document.createElement('li');
      end.textContent = found.length ? 'and ' + (found.length - 5) + ' more' : 'No build under that name. You can still set one up by hand.';
      hits.appendChild(end);
    };
    input.addEventListener('input', show);
    show();
  }

  // Next to the list there is always one picture, so the open scenario stays open on wide screens
  [].forEach.call(document.querySelectorAll('.scen summary'), function (s) {
    s.addEventListener('click', function (e) { if (s.parentNode.open && innerWidth > 860) e.preventDefault(); });
  });

  // The career that plays while you scroll. Without JS, with reduced motion or on a low screen it is a list of moments.
  var root = document.querySelector('[data-run]');
  if (!root || !window.CSS || !CSS.supports('position', 'sticky')) return;
  var calm = matchMedia('(prefers-reduced-motion: reduce)');

  var N = TURNS.length, HOLD = 11, LEAD = 6;
  var beats = [].slice.call(root.querySelectorAll('[data-k]'));
  var holdAt = {};
  beats.forEach(function (b) { holdAt[b.dataset.k] = b; });
  // one step per frame, a longer stop at each moment
  var steps = [];
  for (var k = 0; k < N; k++) {
    if (holdAt[k]) holdAt[k].step = steps.length + LEAD;
    steps.push([k, null]);
    if (holdAt[k]) for (var h = 0; h < HOLD; h++) steps.push([k, holdAt[k]]);
  }
  var INTRO = 0.75;                       // of a screen height, until the triangle fills the stage
  var PX = 25;                            // scroll distance per step
  var stage = root.querySelector('.stage'), canvas = root.querySelector('canvas'), ctx = canvas.getContext('2d');
  var turnEl = root.querySelector('[data-turn]'), dateEl = root.querySelector('[data-date]');
  var facts = root.querySelector('.hero__facts');
  var blocks = [].slice.call(document.querySelectorAll('main > section:not([data-run]), .foot'));
  var frames = [], drawn = -1, shownTurn = 0, active = null, vh = 0, vw = innerWidth, live = false, loading = false, fontsIn = false, queued = false, place = null;

  function top(el) { return el.getBoundingClientRect().top + scrollY; }
  function size() {
    if (!live) return;
    vh = stage.clientHeight;
    if (fontsIn) root.style.setProperty('--start', facts.offsetTop + facts.offsetHeight + 26 + 'px');
    root.style.height = Math.round(vh * (1 + INTRO) + steps.length * PX) + 'px';
  }
  function date(t) {
    if (t < 12) return 'Junior Year, before the debut';
    if (t > 72) return 'The finals';
    var y = ['Junior', 'Classic', 'Senior'][Math.floor((t - 1) / 24)], m = (t - 1) % 24;
    return y + ' Year, ' + (m % 2 ? 'late ' : 'early ') + ['January', 'February', 'March', 'April', 'May', 'June', 'July', 'August', 'September', 'October', 'November', 'December'][Math.floor(m / 2)];
  }
  function paint(k) {
    // nearest frame that is already here
    for (var d = 0; d < N; d++) {
      var c = frames[k - d] && frames[k - d].ok ? k - d : frames[k + d] && frames[k + d].ok ? k + d : -1;
      if (c > -1) { if (c !== drawn) { drawn = c; ctx.drawImage(frames[c], 0, 0, 486, 864); canvas.style.opacity = 1; } return; }
    }
  }
  // where the visitor is, in terms that survive a new layout
  function note() {
    if (root.getBoundingClientRect().bottom > innerHeight / 2) {
      var y = scrollY - top(root), at = -1;
      if (live) at = Math.floor((y - vh * INTRO) / PX);
      else beats.forEach(function (b) { if (b.getBoundingClientRect().top < innerHeight / 2) at = b.step; });
      place = { step: at };
      return;
    }
    blocks.forEach(function (b) {
      var r = b.getBoundingClientRect();
      if (r.top < innerHeight / 2) place = { block: b, part: (innerHeight / 2 - r.top) / r.height };
    });
  }
  function back(p) {
    var y = top(root);
    if (p.block) y = top(p.block) + p.part * p.block.offsetHeight - innerHeight / 2;
    else if (p.step >= 0 && live) y += vh * INTRO + p.step * PX;
    else if (p.step >= 0) {
      var last = null;
      beats.forEach(function (b) { if (b.step - LEAD <= p.step) last = b; });
      if (last) y = top(last) - 16;
    }
    scrollTo(0, Math.max(0, y));
  }
  function update() {
    queued = false;
    note();
    var y = scrollY - top(root);
    if (!live || y > root.offsetHeight + 200) return;
    var intro = Math.max(0, Math.min(1, y / (vh * INTRO)));
    root.style.setProperty('--in', intro.toFixed(4));
    root.classList.toggle('full', intro >= 1);
    root.style.setProperty('--run', (Math.max(0, y - vh * INTRO) / vh * 0.75 % 1).toFixed(4));
    root.classList.toggle('gone', intro > 0.45);
    var s = Math.max(0, Math.min(steps.length - 1, Math.floor((y - vh * INTRO) / PX)));
    var step = steps[s], t = TURNS[step[0]];
    paint(step[0]);
    if (t !== shownTurn) {
      shownTurn = t; turnEl.textContent = t; dateEl.textContent = date(t);
      root.style.setProperty('--t', (t / 77).toFixed(4));
    }
    var b = intro >= 1 ? step[1] : null;
    if (b !== active) { if (active) active.classList.remove('on'); if (b) b.classList.add('on'); active = b; root.classList.toggle('done', b === beats[beats.length - 1]); }
  }
  function ask() { if (!queued) { queued = true; requestAnimationFrame(update); } }

  // every third frame first, then the gaps, so scrolling works early
  function load() {
    if (loading || !live) return;
    loading = true;
    var order = [];
    [0, 1, 2].forEach(function (o) { for (var k = o; k < N; k += 3) order.push(k); });
    beats.forEach(function (b) { order.splice(6, 0, +b.dataset.k); });
    var i = 0;
    // a few downloads in parallel
    for (var p = 0; p < 5; p++) (function next() {
      if (i >= order.length) return;
      var k = order[i++];
      if (frames[k]) return next();
      var im = frames[k] = new Image();
      im.onload = function () { im.ok = true; ask(); next(); };
      im.onerror = next;
      im.src = 'assets/career/' + ('00' + k).slice(-3) + '.webp';
    })();
  }
  // Picks the scrolling career or the list, again after a rotation, and keeps the visitor's place.
  function fit() {
    var want = !calm.matches && innerHeight >= 500, was = place, moved = want !== live || innerWidth !== vw;
    vw = innerWidth;
    if (want !== live) {
      live = want;
      root.classList.toggle('live', live);
      if (!live) {
        root.classList.remove('full', 'gone', 'done');
        root.style.cssText = canvas.style.cssText = '';
        if (active) active.classList.remove('on');
        active = null; drawn = -1; shownTurn = 0;
      }
    }
    size();
    if (moved && was) back(was);
    update();
    if (document.readyState === 'complete') load();
  }
  document.fonts.ready.then(function () { fontsIn = true; size(); update(); });
  addEventListener('scroll', ask, { passive: true });
  addEventListener('resize', fit);
  if (calm.addEventListener) calm.addEventListener('change', fit);
  addEventListener('load', load);
  fit();
})();
