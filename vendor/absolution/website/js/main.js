/* ============================================================
   ABSOLUTE MAGIN — landing site interactions
   ============================================================ */
(() => {
  "use strict";

  /* ---------- Year ---------- */
  const yearEl = document.getElementById("year");
  if (yearEl) yearEl.textContent = new Date().getFullYear();

  /* ---------- Nav: scrolled state ---------- */
  const nav = document.getElementById("nav");
  const onScroll = () => {
    if (window.scrollY > 24) nav.classList.add("scrolled");
    else nav.classList.remove("scrolled");
  };
  onScroll();
  window.addEventListener("scroll", onScroll, { passive: true });

  /* ---------- Mobile menu ---------- */
  const navToggle = document.getElementById("navToggle");
  const navLinks = document.querySelector(".nav-links");
  if (navToggle && navLinks) {
    const closeMenu = () => {
      navLinks.classList.remove("open");
      navToggle.setAttribute("aria-expanded", "false");
    };
    navToggle.addEventListener("click", () => {
      const open = navLinks.classList.toggle("open");
      navToggle.setAttribute("aria-expanded", String(open));
    });
    navLinks.querySelectorAll("a").forEach((a) => a.addEventListener("click", closeMenu));
  }

  /* ---------- Reveal on scroll ---------- */
  const reveals = document.querySelectorAll(".reveal");
  if ("IntersectionObserver" in window) {
    const io = new IntersectionObserver(
      (entries) => {
        entries.forEach((e) => {
          if (e.isIntersecting) {
            e.target.classList.add("in");
            io.unobserve(e.target);
          }
        });
      },
      { threshold: 0.12 }
    );
    reveals.forEach((el, i) => {
      el.style.transitionDelay = Math.min(i % 6, 5) * 60 + "ms";
      io.observe(el);
    });
  } else {
    reveals.forEach((el) => el.classList.add("in"));
  }

  /* ---------- Stat count-up ---------- */
  const counters = document.querySelectorAll("[data-count]");
  const fmt = (v) => v.toLocaleString("en-US");
  const animate = (el) => {
    const target = parseInt(el.dataset.count, 10) || 0;
    const dur = 1400;
    const start = performance.now();
    const step = (now) => {
      const p = Math.min((now - start) / dur, 1);
      const eased = 1 - Math.pow(1 - p, 3);
      el.textContent = fmt(Math.round(target * eased)) + (el.dataset.count === "16000" ? "+" : "");
      if (p < 1) requestAnimationFrame(step);
    };
    requestAnimationFrame(step);
  };
  if ("IntersectionObserver" in window) {
    const cio = new IntersectionObserver(
      (entries) => {
        entries.forEach((e) => {
          if (e.isIntersecting) {
            animate(e.target);
            cio.unobserve(e.target);
          }
        });
      },
      { threshold: 0.5 }
    );
    counters.forEach((el) => cio.observe(el));
  } else {
    counters.forEach((el) => (el.textContent = fmt(parseInt(el.dataset.count, 10))));
  }

  /* ---------- Trailer play ---------- */
  const playBtn = document.getElementById("trailerPlay");
  const veil = document.getElementById("trailerVeil");
  const frame = document.getElementById("trailerFrame");
  if (playBtn && veil && frame) {
    const startTrailer = () => {
      veil.classList.add("hidden");
      playBtn.classList.add("hidden");
      // Restart the scene from the top for a fresh play-through.
      frame.src = "trailer/index.html?play=1";
    };
    playBtn.addEventListener("click", startTrailer);
    // Keyboard: Enter/Space on the stage plays too.
    const stage = document.getElementById("trailerStage");
    if (stage) {
      stage.addEventListener("keydown", (ev) => {
        if (ev.key === "Enter" || ev.key === " ") {
          ev.preventDefault();
          if (!playBtn.classList.contains("hidden")) startTrailer();
        }
      });
      stage.setAttribute("tabindex", "0");
      stage.setAttribute("role", "button");
      stage.setAttribute("aria-label", "Play the Absolute Magin trailer");
    }
  }

  /* ---------- Lightbox ---------- */
  const lb = document.getElementById("lightbox");
  const lbImg = document.getElementById("lbImg");
  const lbClose = document.getElementById("lbClose");
  const openLb = (src) => {
    lbImg.src = src;
    lb.hidden = false;
    document.body.style.overflow = "hidden";
  };
  const closeLb = () => {
    lb.hidden = true;
    lbImg.src = "";
    document.body.style.overflow = "";
  };
  document.querySelectorAll(".g-item").forEach((fig) => {
    fig.addEventListener("click", () => openLb(fig.dataset.big));
  });
  if (lbClose) lbClose.addEventListener("click", closeLb);
  if (lb) {
    lb.addEventListener("click", (ev) => {
      if (ev.target === lb) closeLb();
    });
  }
  document.addEventListener("keydown", (ev) => {
    if (ev.key === "Escape" && lb && !lb.hidden) closeLb();
  });

  /* ---------- Video cards → jump to trailer ---------- */
  document.querySelectorAll(".video-card").forEach((card) => {
    card.addEventListener("click", () => {
      document.getElementById("trailer").scrollIntoView({ behavior: "smooth" });
      setTimeout(() => playBtn && playBtn.click(), 650);
    });
  });
})();
