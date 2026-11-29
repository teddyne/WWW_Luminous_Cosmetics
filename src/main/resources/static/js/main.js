// Luminous - JS nho, khong framework: slider, an/hien mat khau, captcha, tim kiem.
function scrollSlider(id, direction) {
  const el = document.getElementById(id);
  if (el) el.scrollBy({ left: direction * 520, behavior: 'smooth' });
}

function togglePassword(inputId, button) {
  const input = document.getElementById(inputId);
  if (!input) return;
  const show = input.type === 'password';
  input.type = show ? 'text' : 'password';
  const icon = button.querySelector('i');
  if (icon) {
    icon.className = show ? 'bi bi-eye-slash' : 'bi bi-eye';
  }
  button.setAttribute('aria-label', show ? 'Ẩn mật khẩu' : 'Hiện mật khẩu');
  button.setAttribute('title', show ? 'Ẩn mật khẩu' : 'Hiện mật khẩu');
}

function showLogoutModal() {
  const params = new URLSearchParams(window.location.search);
  if (!params.has('logout')) return;
  const el = document.getElementById('logoutSuccessModal');
  if (el && window.bootstrap && window.bootstrap.Modal) {
    new window.bootstrap.Modal(el).show();
  }
  params.delete('logout');
  const rest = params.toString();
  const url = window.location.pathname + (rest ? '?' + rest : '');
  window.history.replaceState({}, '', url);
}

function refreshCaptcha() {
  const img = document.getElementById('captchaImg');
  if (img) img.src = '/captcha.png?t=' + Date.now();
  const input = document.getElementById('captchaInput');
  if (input) { input.value = ''; input.focus(); }
}

// Ham nay khong con nut nao goi nua (header da bo o tim kiem), giu lai
// de khong vo neu template cu nao con goi no.
function toggleMobileSearch() {
  const box = document.getElementById('mobileSearchBox');
  if (box) box.classList.toggle('d-none');
}

// Dem nguoc Flash Sale: moi khoi co data-countdown-target (ISO local) rieng,
// cap nhat tung giay; an o Ngay khi con duoi 24 gio. Co bao nhieu chuong trinh
// thi chay bay nhieu dong ho.
function startFlashCountdown() {
  var boxes = document.querySelectorAll('[data-countdown-target]');
  if (!boxes.length) return;
  var pad = function (n) { return String(n).padStart(2, '0'); };
  boxes.forEach(function (box) {
    var target = new Date(box.getAttribute('data-countdown-target')).getTime();
    if (isNaN(target)) return;
    var daysEl = box.querySelector('.cd-days');
    var hoursEl = box.querySelector('.cd-hours');
    var minsEl = box.querySelector('.cd-mins');
    var secsEl = box.querySelector('.cd-secs');
    var daysBox = box.querySelector('.cd-days-box');
    var started = false;
    var tick = function () {
      var diff = Math.max(0, target - Date.now());
      var days = Math.floor(diff / 86400000);
      var hours = Math.floor((diff % 86400000) / 3600000);
      var mins = Math.floor((diff % 3600000) / 60000);
      var secs = Math.floor((diff % 60000) / 1000);
      if (daysEl) daysEl.textContent = pad(days);
      if (hoursEl) hoursEl.textContent = pad(hours);
      if (minsEl) minsEl.textContent = pad(mins);
      if (secsEl) secsEl.textContent = pad(secs);
      if (daysBox) daysBox.style.display = days > 0 ? '' : 'none';
      if (diff <= 0) {
        clearInterval(timer);
        if (started) setTimeout(function () { location.reload(); }, 1000);
        return;
      }
      started = true;
    };
    var timer = setInterval(tick, 1000);
    tick();
  });
}

// Nut truot slider Flash Sale: id slider va huong doc tu data-attribute
// (id sinh theo tung chuong trinh nen khong viet cung trong onclick).
function bindFlashSliderButtons() {
  document.querySelectorAll('.slider-edge-btn[data-slider-id]').forEach(function (btn) {
    btn.addEventListener('click', function () {
      scrollSlider(btn.getAttribute('data-slider-id'),
          parseInt(btn.getAttribute('data-slider-dir'), 10));
    });
  });
}

// Xoa nhieu thong bao (trang Thong Bao cua khach): tick chon tung dong,
// "Chon tat ca", hien thanh xoa khi co lua chon, bam Xoa thi hoi xac nhan
// bang modal roi moi gui form.
function bindNotifBulk() {
  var form = document.getElementById('notifDeleteForm');
  if (!form) return;
  var bar = document.getElementById('notifBulkBar');
  var countEl = document.getElementById('notifBulkCount');
  var selectAll = document.getElementById('notifSelectAll');
  var checks = form.querySelectorAll('.notif-check');
  var update = function () {
    var checked = form.querySelectorAll('.notif-check:checked');
    if (countEl) countEl.textContent = checked.length;
    if (bar) bar.hidden = checked.length === 0;
    if (selectAll) {
      selectAll.checked = checks.length > 0 && checked.length === checks.length;
      selectAll.indeterminate = checked.length > 0 && checked.length < checks.length;
    }
  };
  checks.forEach(function (c) { c.addEventListener('change', update); });
  if (selectAll) {
    selectAll.addEventListener('change', function () {
      checks.forEach(function (c) { c.checked = selectAll.checked; });
      update();
    });
  }
  var deleteBtn = document.getElementById('notifDeleteBtn');
  var modalEl = document.getElementById('notifDeleteModal');
  if (deleteBtn && modalEl) {
    deleteBtn.addEventListener('click', function () {
      var n = form.querySelectorAll('.notif-check:checked').length;
      if (!n) return;
      var text = document.getElementById('notifDeleteText');
      if (text) text.textContent = 'Xóa ' + n + ' thông báo đã chọn?';
      new bootstrap.Modal(modalEl).show();
    });
  }
  var confirmBtn = document.getElementById('notifDeleteConfirm');
  if (confirmBtn) confirmBtn.addEventListener('click', function () { form.submit(); });
  update();
}

document.addEventListener('DOMContentLoaded', function () {
  showLogoutModal();
  startFlashCountdown();
  bindFlashSliderButtons();
  bindNotifBulk();
  document.querySelectorAll('a.page-transition-link').forEach(function (link) {
    link.addEventListener('click', function (e) {
      const href = link.getAttribute('href');
      if (!href || href.startsWith('#')) return;
      e.preventDefault();
      document.body.classList.add('page-fade-out');
      setTimeout(function () { window.location.href = href; }, 50);
    });
  });
  var menuPage = document.getElementById('menuPage');
  var leftWrap = menuPage ? menuPage.querySelector('.menu-page-left-wrap') : null;
  var productBtn = document.getElementById('menuProductBtn');
  if (menuPage && leftWrap && productBtn) {
    var hideTimer = null;
    productBtn.addEventListener('mouseenter', function () {
      if (hideTimer) { clearTimeout(hideTimer); hideTimer = null; }
      menuPage.classList.add('menu-page--show-filter');
      productBtn.setAttribute('aria-expanded', 'true');
    });
    leftWrap.addEventListener('mouseenter', function () {
      if (hideTimer) { clearTimeout(hideTimer); hideTimer = null; }
    });
    leftWrap.addEventListener('mouseleave', function () {
      if (window.__menuFilterLocked) return;
      hideTimer = setTimeout(function () {
        menuPage.classList.remove('menu-page--show-filter');
        productBtn.setAttribute('aria-expanded', 'false');
      }, 250);
    });
  }

  // Hieu ung xuat hien muot khi cuon trang: gan .reveal cho cac section
  // trong <main> (ap dung cho moi trang dung layout chung), hien dan khi
  // vao tam nhin. Ton trong tuy chon giam chuyen dong cua trinh duyet.
  if ('IntersectionObserver' in window) {
    var revealEls = document.querySelectorAll('main section, main .product-card, main .blog-card');
    var observer = new IntersectionObserver(function (entries) {
      entries.forEach(function (entry) {
        if (entry.isIntersecting) {
          entry.target.classList.add('visible');
          observer.unobserve(entry.target);
        }
      });
    }, { threshold: 0.08, rootMargin: '0px 0px -40px 0px' });
    revealEls.forEach(function (el) {
      el.classList.add('reveal');
      observer.observe(el);
    });
  }
  document.querySelectorAll('.menu-page .menu-item, .menu-page-filter a').forEach(function (item) {
    item.addEventListener('click', function () {
      document.querySelectorAll('.menu-page .menu-item, .menu-page-filter a').forEach(function (el) {
        el.classList.remove('active');
      });
      item.classList.add('active');
    });
  });

  // Dem so thong ke (count-up): chay khi cuon toi, chi chay 1 lan.
  // Doc muc tieu + hau to tu data-target / data-decimals / data-suffix.
  var countEls = document.querySelectorAll('.count-up');
  if (countEls.length && 'IntersectionObserver' in window) {
    var countObserver = new IntersectionObserver(function (entries) {
      entries.forEach(function (entry) {
        if (!entry.isIntersecting) return;
        var el = entry.target;
        countObserver.unobserve(el);
        var target = parseFloat(el.getAttribute('data-target') || '0');
        var decimals = parseInt(el.getAttribute('data-decimals') || '0', 10);
        var suffix = el.getAttribute('data-suffix') || '';
        var prefix = el.getAttribute('data-prefix') || '';
        var format = function (v) { return decimals > 0 ? v.toFixed(decimals) : String(Math.round(v)); };
        if (window.matchMedia('(prefers-reduced-motion: reduce)').matches) {
          el.textContent = prefix + format(target) + suffix;
          return;
        }
        var start = null;
        var duration = 1200;
        var frame = function (ts) {
          if (start === null) start = ts;
          var p = Math.min((ts - start) / duration, 1);
          var eased = 1 - Math.pow(1 - p, 3);
          el.textContent = prefix + format(target * eased) + suffix;
          if (p < 1) requestAnimationFrame(frame);
        };
        requestAnimationFrame(frame);
      });
    }, { threshold: 0.4 });
    countEls.forEach(function (el) { countObserver.observe(el); });
  }
});

function toggleProductFilter() {
  const page = document.getElementById('menuPage');
  const btn = document.getElementById('menuProductBtn');
  if (!page) return;
  const show = page.classList.toggle('menu-page--show-filter');
  window.__menuFilterLocked = show;
  if (btn) btn.setAttribute('aria-expanded', show ? 'true' : 'false');
}
