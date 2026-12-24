/**
 * Bapi Digital - Home hero: a curved gallery passage with the shop's own products on the walls.
 * Based on the MotionSites "Zestwell" design, rebuilt without WebGL: the walls and floor are drawn on a
 * canvas and the prints are real links placed with CSS 3D, so images from any host work.
 *
 * Units are metres; the ring's centre is the origin. A pose is { th, r, yaw, y, pitch }.
 */
(function () {
  const R = 18, RIN = 12.2, H = 6.2;          // outer wall, inner wall, wall height
  const PW = 1.5, PH = 1.7, PY = 1.95;        // print size and centre height
  const S = 260;                              // CSS pixels per metre for the print elements
  const OUTER = 36, INNER = 24, STEP = Math.PI * 2 / OUTER;
  const MAX_PRODUCTS = 12;
  const TAU = 0.36;                           // smoothing time constant (s)
  const SCROLL_WALK = 0.0005;                 // page scroll also walks forward, gently

  const clamp = (v, a, b) => Math.min(b, Math.max(a, v));
  const reduced = window.matchMedia('(prefers-reduced-motion: reduce)');

  function mount(root, products, { onFocus } = {}) {
    const canvas = root.querySelector('.passage-canvas');
    const stage = root.querySelector('.passage-stage');
    const world = root.querySelector('.passage-world');
    const ctx = canvas.getContext('2d');
    const list = products.slice(0, MAX_PRODUCTS);

    let w = 0, h = 0, P = 1, portrait = false, dpr = 1;
    let colors = null;
    let pose = null, walkTh = 0, targetTh = 0;
    let glide = null, focused = null, visible = true, raf = 0, last = 0;

    const offset = () => portrait ? 0.14 + 0.9 * STEP : 0.14;
    const scrollTh = () => reduced.matches ? 0 : -window.scrollY * SCROLL_WALK;
    const walkPose = (th) => portrait
      ? { th, r: 15.4, yaw: -0.42, y: 1.90, pitch: -0.30 }
      : { th, r: 15.6, yaw: -0.30, y: 1.92, pitch: -0.12 };
    function focusPose(item) {
      const d = portrait ? 4.1 : 3.3;
      return { th: item.angle, r: item.outer ? R - d : RIN + d, yaw: item.outer ? Math.PI / 2 : -Math.PI / 2, y: PY - (portrait ? 0.95 : 0.3), pitch: 0 };
    }

    // ---- Prints ----
    const items = [];
    function addItem(angle, outer, product) {
      const rad = outer ? R - 0.03 : RIN + 0.03;
      const nx = outer ? -Math.cos(angle) : Math.cos(angle);
      const nz = outer ? -Math.sin(angle) : Math.sin(angle);
      const x = rad * Math.cos(angle), z = rad * Math.sin(angle);
      const b = Math.atan2(nx, nz);
      const el = document.createElement('a');
      el.className = outer ? 'passage-print' : 'passage-print is-inner';
      el.href = `product.html?id=${encodeURIComponent(product.id)}`;
      el.tabIndex = -1;            // the product grid below is the keyboard / screen-reader route
      el.draggable = false;
      el.style.width = PW * S + 'px';
      el.style.height = PH * S + 'px';
      el.style.transform = `translate3d(${x * S - PW * S / 2}px, ${-PY * S - PH * S / 2}px, ${z * S}px) rotateY(${b}rad)`;
      el.innerHTML = `<span class="passage-frame"><img alt="" draggable="false" decoding="async"></span>
        <span class="passage-label"><b>${escapeHtml(product.name)}</b><i>${escapeHtml(product.category || '')}</i>
        <small>${formatPrice(Shop.effectivePrice(product))}</small></span>`;
      const item = { el, angle, outer, product, x, z, nx, nz, img: el.querySelector('img'), shown: null, clip: '' };
      el.addEventListener('click', (e) => {
        if (e.ctrlKey || e.metaKey || e.shiftKey) return;
        if (moved) { e.preventDefault(); return; }
        if (focused === item) return;          // second click opens the product page
        e.preventDefault();
        focusOn(item);
      });
      world.appendChild(el);
      items.push(item);
    }
    if (list.length) {
      for (let s = 0; s < OUTER; s++) addItem(s * STEP, true, list[s % list.length]);
      for (let k = 0; k < INNER; k++) addItem((k + 0.5) * Math.PI * 2 / INNER, false, list[(k + 4) % list.length]);
    }

    // True when the straight line from the camera to (x, z) passes through the inner pillar
    function behindPillar(cx, cz, x, z) {
      const dx = x - cx, dz = z - cz, len2 = dx * dx + dz * dz;
      const t = clamp(-(cx * dx + cz * dz) / len2, 0, 1);
      const px = cx + dx * t, pz = cz + dz * t;
      return px * px + pz * pz < RIN * RIN;
    }

    function placePrints(cx, cz, phi) {
      const fx = Math.sin(phi), fz = -Math.cos(phi);
      for (const it of items) {
        const dx = it.x - cx, dz = it.z - cz;
        const depth = dx * fx + dz * fz;
        const dist = Math.hypot(dx, dz);
        let show = depth > -PW && (-dx * it.nx - dz * it.nz) > 0.02;
        let clip = '';
        // Element's own left-to-right direction on the floor plan
        const ux = it.nz, uz = -it.nx;
        const at = (q) => behindPillar(cx, cz, it.x + ux * PW * (q - 0.5), it.z + uz * PW * (q - 0.5));
        if (show && it.outer) {
          const l = at(-0.05), r = at(1.05);
          if (l && r) show = false;
          else if (l !== r) {                  // partly hidden: find where the pillar cuts the print
            let lo = -0.05, hi = 1.05;
            for (let i = 0; i < 9; i++) { const m = (lo + hi) / 2; if (at(m) === l) lo = m; else hi = m; }
            const cut = clamp(lo, 0, 1) * 100;
            clip = l ? `inset(-20% -5% -40% ${cut}%)` : `inset(-20% ${100 - cut}% -40% -5%)`;
          }
        }
        if (show !== it.shown) {
          it.shown = show;
          it.el.style.visibility = show ? 'visible' : 'hidden';
          if (show && !it.img.src) it.img.src = it.product.images[0];
        }
        if (!show) continue;
        if (clip !== it.clip) { it.clip = clip; it.el.style.clipPath = clip || 'none'; }
        it.el.style.opacity = (1 - 0.55 * clamp((dist - 10) / 12, 0, 1)).toFixed(3);
      }
    }

    // ---- Walls, floor and ceiling: one ray per column ----
    function readColors() {
      const c = getComputedStyle(canvas);
      colors = { wall: c.color, floor: c.backgroundColor, ceil: c.borderTopColor, shade: c.outlineColor, clear: c.outlineColor.replace(/[\d.]+\)$/, '0)') };
    }

    function drawRoom(cx, cz, cy, phi, hor) {
      // x runs in whole device pixels, so neighbouring columns meet without seams
      const cw = canvas.width, col = Math.max(2, Math.round(cw / 480));
      const fx = Math.sin(phi), fz = -Math.cos(phi), rx = Math.cos(phi), rz = Math.sin(phi);
      ctx.setTransform(1, 0, 0, dpr, 0, 0);
      ctx.fillStyle = colors.ceil; ctx.fillRect(0, 0, cw, h);
      ctx.fillStyle = colors.floor; ctx.fillRect(0, hor, cw, h - hor);
      const cc = cx * cx + cz * cz;
      for (let x = 0; x < cw; x += col) {
        const u = ((x + col / 2) / dpr - w / 2) / P;
        const dx = fx + u * rx, dz = fz + u * rz;
        const a = dx * dx + dz * dz, b = cx * dx + cz * dz;
        const di = b * b - a * (cc - RIN * RIN);
        let t = -1, inner = false;
        if (di >= 0) { t = (-b - Math.sqrt(di)) / a; inner = t > 0; }
        if (!inner) t = (-b + Math.sqrt(Math.max(0, b * b - a * (cc - R * R)))) / a;
        const top = hor - (H - cy) / t * P, bot = hor + cy / t * P, hh = bot - top;
        ctx.fillStyle = colors.wall;
        ctx.fillRect(x, top, col, hh);
        // Soft shading: darker at the ceiling and skirting, a little deeper with distance
        const g = ctx.createLinearGradient(0, top, 0, bot + hh * 0.09);
        ctx.fillStyle = g;
        g.addColorStop(0, colors.shade); g.addColorStop(0.24, colors.clear);
        g.addColorStop(0.7, colors.clear); g.addColorStop(0.915, colors.shade);
        g.addColorStop(0.92, colors.shade); g.addColorStop(1, colors.clear);
        ctx.globalAlpha = 0.5;
        ctx.fillRect(x, top, col, hh * 1.09);
        // Curved walls catch the light at an angle
        ctx.globalAlpha = inner ? 0.05 + 0.25 * clamp((t - 3) / 9, 0, 1) : 0.22 * clamp((t - 4) / 16, 0, 1);
        ctx.fillStyle = colors.shade;
        ctx.fillRect(x, top, col, hh);
        ctx.globalAlpha = 1;
      }
    }

    function render() {
      const p = pose, phi = p.th + p.yaw;
      const cx = p.r * Math.cos(p.th), cz = p.r * Math.sin(p.th);
      const hor = h / 2 + p.pitch * P;
      stage.style.perspectiveOrigin = `50% ${hor}px`;
      world.style.top = hor + 'px';
      world.style.transform = `translateZ(${P}px) rotateY(${phi}rad) translate3d(${-cx * S}px, ${p.y * S}px, ${-cz * S}px)`;
      placePrints(cx, cz, phi);
      drawRoom(cx, cz, p.y, phi, hor);
    }

    // ---- Movement ----
    function startGlide(to, ms, ease) {
      if (reduced.matches) ms = 0;
      glide = { from: { ...pose }, to, t0: performance.now(), ms, ease };
      wake();
    }
    const out = (n) => (t) => 1 - Math.pow(1 - t, n);
    const focusEase = { th: out(4), yaw: out(2), r: out(3), y: out(3), pitch: out(3) };
    const expo = (t) => t >= 1 ? 1 : 1 - Math.pow(2, -10 * t);

    /** The copy of an angle nearest the camera, so it goes the short way round. */
    function nearest(angle, ref) { return angle + Math.round((ref - angle) / (Math.PI * 2)) * Math.PI * 2; }

    function focusOn(item) {
      if (focused) focused.el.classList.remove('is-focused');
      focused = item;
      item.el.classList.add('is-focused');
      const to = focusPose(item);
      to.th = nearest(to.th, pose.th);
      root.classList.add('is-focus');
      startGlide(to, 950, focusEase);
      if (onFocus) onFocus(item.product);
    }

    function stepBack() {
      if (!focused) return;
      focused.el.classList.remove('is-focused');
      focused = null;
      root.classList.remove('is-focus');
      walkTh = targetTh = pose.th + offset() - scrollTh();
      startGlide(walkPose(walkTh + scrollTh()), 950, focusEase);
      if (onFocus) onFocus(null);
    }

    function step(d) {
      if (!items.length) return;
      if (focused) {
        const slot = ((Math.round(pose.th / STEP) - d) % OUTER + OUTER) % OUTER;
        focusOn(items[slot]);
        return;
      }
      const cur = targetTh + scrollTh();
      targetTh = (Math.round((cur - offset()) / STEP) - d) * STEP + offset() - scrollTh();
      wake();
    }

    function frame(now) {
      raf = 0;
      if (!visible || !w) return;
      const dt = Math.min(0.1, (now - last) / 1000 || 0.016);
      last = now;
      let busy = false;
      if (glide) {
        const t = glide.ms ? clamp((now - glide.t0) / glide.ms, 0, 1) : 1;
        for (const k of Object.keys(pose)) {
          const e = typeof glide.ease === 'function' ? glide.ease : glide.ease[k];
          pose[k] = glide.from[k] + (glide.to[k] - glide.from[k]) * e(t);
        }
        if (t >= 1) glide = null;
        busy = true;
      } else if (!focused) {
        const goal = targetTh;
        walkTh = reduced.matches ? goal : walkTh + (goal - walkTh) * (1 - Math.exp(-dt / TAU));
        if (Math.abs(goal - walkTh) < 0.00005) walkTh = goal; else busy = true;
        pose = walkPose(walkTh + scrollTh());
      }
      render();
      if (busy) wake();
    }
    function wake() { if (!raf) { if (!last || performance.now() - last > 200) last = performance.now(); raf = requestAnimationFrame(frame); } }

    // ---- Input ----
    let drag = null, moved = false;
    root.addEventListener('pointerdown', (e) => {
      moved = false;
      if (e.button || e.target.closest('.passage-ui a, .passage-ui button')) return;
      drag = { x: e.clientX, th: targetTh, k: portrait ? 0.0042 : 0.0022, id: e.pointerId };
    });
    root.addEventListener('pointermove', (e) => {
      if (!drag || e.pointerId !== drag.id) return;
      const dx = e.clientX - drag.x;
      if (!moved && Math.abs(dx) < 7) return;
      if (!moved) {
        moved = true;
        root.classList.add('is-dragging');
        if (focused) { stepBack(); drag.th = targetTh; drag.x = e.clientX; return; }
      }
      targetTh = drag.th + (e.clientX - drag.x) * drag.k;
      if (!glide) wake();
    });
    const endDrag = () => { drag = null; root.classList.remove('is-dragging'); };
    window.addEventListener('pointerup', endDrag);
    window.addEventListener('pointercancel', endDrag);
    root.addEventListener('click', (e) => {
      if (focused && !moved && !e.target.closest('.passage-print, .passage-ui a, .passage-ui button, .passage-card')) stepBack();
    });
    document.addEventListener('keydown', (e) => { if (e.key === 'Escape' && focused && !document.querySelector('dialog[open]')) stepBack(); });
    window.addEventListener('scroll', () => { if (visible && !focused) wake(); }, { passive: true });

    // ---- Size, theme, visibility ----
    function resize() {
      w = root.clientWidth; h = root.clientHeight;
      if (!w || !h) return;
      const was = portrait;
      portrait = w < h * 1.05;
      dpr = Math.min(window.devicePixelRatio || 1, 2);
      canvas.width = Math.round(w * dpr); canvas.height = Math.round(h * dpr);
      P = h / 2 / Math.tan((portrait ? 62 : 56) / 2 * Math.PI / 180);
      stage.style.perspective = P + 'px';
      readColors();
      if (!pose) {
        walkTh = targetTh = offset();
        pose = walkPose(walkTh + scrollTh());
        pose.th += 0.16; pose.r -= 0.35;       // a gentle first step into the passage
        startGlide(walkPose(walkTh + scrollTh()), 1400, expo);
      } else if (was !== portrait) {
        glide = null;
        pose = focused ? { ...focusPose(focused), th: nearest(focused.angle, pose.th) } : walkPose(walkTh + scrollTh());
      }
      render();
      wake();
    }
    new ResizeObserver(resize).observe(root);
    // Theme button and the admin's saved colours both change attributes on <html>
    new MutationObserver(() => { readColors(); if (pose) wake(); })
      .observe(document.documentElement, { attributes: true, attributeFilter: ['data-theme', 'style'] });
    new IntersectionObserver((en) => { visible = en[0].isIntersecting; if (visible) wake(); }).observe(root);

    root.classList.toggle('is-empty', !items.length);
    return { next: () => step(1), prev: () => step(-1), stepBack };
  }

  window.Passage = { mount };
})();
