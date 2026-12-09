(function () {
  var video = document.querySelector('[data-loop]');
  var toggle = document.querySelector('[data-loop-toggle]');
  if (!video || !toggle) return;

  var label = toggle.querySelector('.sr');
  var reduceMotion = window.matchMedia('(prefers-reduced-motion: reduce)');
  var saveData = navigator.connection && navigator.connection.saveData;
  var loaded = false;
  var wanted = false;
  var visible = true;

  // The loop is fetched only after the page itself has loaded, so it never competes with first paint.
  function load() {
    if (loaded) return;
    loaded = true;
    video.querySelectorAll('source[data-src]').forEach(function (s) {
      s.src = s.getAttribute('data-src');
      s.removeAttribute('data-src');
    });
    video.load();
  }

  function render() {
    var playing = wanted;
    toggle.setAttribute('aria-pressed', playing ? 'true' : 'false');
    label.textContent = playing ? 'Pause the career loop' : 'Play the career loop';
  }

  function sync() {
    if (wanted && visible) {
      load();
      var p = video.play();
      if (p && p.catch) p.catch(function () { wanted = false; render(); });
    } else {
      video.pause();
    }
    render();
  }

  toggle.hidden = false;
  toggle.addEventListener('click', function () {
    wanted = !wanted;
    sync();
  });

  if ('IntersectionObserver' in window) {
    new IntersectionObserver(function (entries) {
      visible = entries[0].isIntersecting;
      sync();
    }).observe(video);
  }

  function autostart() {
    if (reduceMotion.matches || saveData) { render(); return; }
    wanted = true;
    sync();
  }

  if (document.readyState === 'complete') autostart();
  else window.addEventListener('load', autostart);
})();
