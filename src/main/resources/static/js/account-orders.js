/* Don mua: modal huy don + modal tra hang 2 buoc (markup o account/fragments.html).
   Nut mo modal chi truyen du lieu qua data-attribute (khong nhung chuoi vao
   event handler trong template). */
(function () {
  'use strict';

  function qs(sel, root) { return (root || document).querySelector(sel); }
  function qsa(sel, root) { return Array.prototype.slice.call((root || document).querySelectorAll(sel)); }

  function showModal(id) {
    var el = document.getElementById(id);
    if (!el || typeof bootstrap === 'undefined') return;
    bootstrap.Modal.getOrCreateInstance(el).show();
  }

  function syncRefundFields(form, prefix) {
    var checked = qs('input[name="refundMethod"]:checked', form);
    var method = checked ? checked.value : '';
    var bank = qs('#' + prefix + 'BankFields');
    var momo = qs('#' + prefix + 'MomoFields');
    var points = qs('#' + prefix + 'PointsHint');
    if (bank) bank.classList.toggle('d-none', method !== 'BANK');
    if (momo) momo.classList.toggle('d-none', method !== 'MOMO');
    if (points) points.classList.toggle('d-none', method !== 'POINTS');
  }

  function syncOtherReason(form, prefix) {
    var checked = qs('input[name="reason"]:checked', form);
    var wrap = qs('#' + prefix + 'CustomReasonWrap');
    if (wrap) wrap.classList.toggle('d-none', !checked || checked.value !== 'Lý do khác');
  }

  function validateReason(form) {
    var checked = qs('input[name="reason"]:checked', form);
    if (!checked) {
      alert('Vui lòng chọn lý do.');
      return false;
    }
    if (checked.value === 'Lý do khác') {
      var custom = qs('textarea[name="customReason"]', form);
      if (!custom || !custom.value.trim()) {
        alert('Vui lòng nhập lý do của bạn.');
        if (custom) custom.focus();
        return false;
      }
    }
    return true;
  }

  function validateRefund(form, sectionEl) {
    var required = sectionEl && !sectionEl.classList.contains('d-none');
    var checked = qs('input[name="refundMethod"]:checked', form);
    if (required && !checked) {
      alert('Vui lòng chọn hình thức hoàn tiền.');
      return false;
    }
    if (!checked) return true;
    if (checked.value === 'BANK') {
      var bankName = qs('input[name="refundBankName"]', form);
      var acc = qs('input[name="refundAccountNumber"]', form);
      var holder = qs('input[name="refundAccountHolder"]', form);
      if (!bankName.value.trim() || !acc.value.trim() || !holder.value.trim()) {
        alert('Vui lòng nhập đủ tên ngân hàng, số tài khoản và tên chủ tài khoản.');
        return false;
      }
    }
    if (checked.value === 'MOMO') {
      var phone = qs('input[name="refundMomoPhone"]', form);
      if (!phone || !/^0\d{9}$/.test(phone.value.trim())) {
        alert('Vui lòng nhập đúng số điện thoại MoMo (10 số, bắt đầu bằng 0).');
        if (phone) phone.focus();
        return false;
      }
    }
    return true;
  }

  /* ---------- Modal huy don ---------- */
  var cancelForm = qs('#cancelOrderForm');
  var cancelRefundBox = qs('#cancelRefundBox');
  var cancelRefundAmount = qs('#cancelRefundAmount');
  var cancelRefundSection = qs('#cancelRefundSection');
  var cancelPointsValue = qs('#cancelPointsValue');

  function openCancel(btn) {
    if (!cancelForm) return;
    cancelForm.reset();
    cancelForm.action = '/account/orders/' + btn.dataset.orderId + '/cancel';
    var code = qs('#cancelOrderCode');
    if (code) code.textContent = btn.dataset.orderCode || '';
    var refundable = btn.dataset.refundable === 'true';
    if (cancelRefundBox) cancelRefundBox.classList.toggle('d-none', !refundable);
    if (cancelRefundAmount) cancelRefundAmount.textContent = btn.dataset.refundAmountText || '';
    if (cancelPointsValue) cancelPointsValue.textContent = btn.dataset.refundPointsText || '';
    if (cancelRefundSection) cancelRefundSection.classList.toggle('d-none', !refundable);
    qsa('.js-refund-vnpay', cancelForm).forEach(function (label) {
      label.classList.toggle('d-none', btn.dataset.payMethod !== 'VNPAY');
    });
    syncRefundFields(cancelForm, 'cancel');
    syncOtherReason(cancelForm, 'cancel');
    showModal('cancelOrderModal');
  }

  qsa('.js-cancel-order').forEach(function (btn) {
    btn.addEventListener('click', function () { openCancel(btn); });
  });

  if (cancelForm) {
    qsa('input[name="refundMethod"]', cancelForm).forEach(function (r) {
      r.addEventListener('change', function () { syncRefundFields(cancelForm, 'cancel'); });
    });
    qsa('input[name="reason"]', cancelForm).forEach(function (r) {
      r.addEventListener('change', function () { syncOtherReason(cancelForm, 'cancel'); });
    });
    cancelForm.addEventListener('submit', function (e) {
      if (!validateReason(cancelForm)) { e.preventDefault(); return; }
      if (!validateRefund(cancelForm, cancelRefundSection)) { e.preventDefault(); }
    });
  }

  /* ---------- Modal tra hang (2 buoc) ---------- */
  var returnForm = qs('#returnOrderForm');
  var returnStep1 = qs('#returnStep1');
  var returnStep2 = qs('#returnStep2');
  var returnToStep2 = qs('#returnToStep2');
  var returnSubmitBtn = qs('#returnSubmitBtn');
  var returnBackStep1 = qs('#returnBackStep1');
  var returnRefundAmount = qs('#returnRefundAmount');
  var returnPointsValue = qs('#returnPointsValue');
  var returnRefundSection = qs('#returnRefundSection');
  var reasonsDamaged = qs('#returnReasonsDamaged');
  var reasonsNotReceived = qs('#returnReasonsNotReceived');

  function showStep(n) {
    if (!returnStep1 || !returnStep2) return;
    returnStep1.classList.toggle('d-none', n !== 1);
    returnStep2.classList.toggle('d-none', n !== 2);
    if (returnToStep2) returnToStep2.classList.toggle('d-none', n !== 1);
    if (returnSubmitBtn) returnSubmitBtn.classList.toggle('d-none', n !== 2);
  }

  function syncSituation() {
    var checked = returnForm ? qs('input[name="situation"]:checked', returnForm) : null;
    if (returnToStep2) returnToStep2.disabled = !checked;
    if (!checked) return;
    var damaged = checked.value === 'RECEIVED_DAMAGED';
    if (reasonsDamaged) reasonsDamaged.classList.toggle('d-none', !damaged);
    if (reasonsNotReceived) reasonsNotReceived.classList.toggle('d-none', damaged);
  }

  function openReturn(btn) {
    if (!returnForm) return;
    returnForm.reset();
    returnForm.action = '/account/orders/' + btn.dataset.orderId + '/return';
    var code = qs('#returnOrderCode');
    if (code) code.textContent = btn.dataset.orderCode || '';
    var refundable = btn.dataset.refundable === 'true';
    if (returnRefundAmount) returnRefundAmount.textContent = btn.dataset.refundAmountText || '';
    if (returnPointsValue) returnPointsValue.textContent = btn.dataset.refundPointsText || '';
    if (returnRefundSection) returnRefundSection.classList.toggle('d-none', !refundable);
    qsa('.js-refund-vnpay', returnForm).forEach(function (label) {
      label.classList.toggle('d-none', btn.dataset.payMethod !== 'VNPAY');
    });
    syncSituation();
    syncRefundFields(returnForm, 'return');
    syncOtherReason(returnForm, 'return');
    showStep(1);
    showModal('returnOrderModal');
  }

  qsa('.js-return-order').forEach(function (btn) {
    btn.addEventListener('click', function () { openReturn(btn); });
  });

  if (returnForm) {
    qsa('input[name="situation"]', returnForm).forEach(function (r) {
      r.addEventListener('change', syncSituation);
    });
    if (returnToStep2) returnToStep2.addEventListener('click', function () { showStep(2); });
    if (returnBackStep1) returnBackStep1.addEventListener('click', function () { showStep(1); });
    qsa('input[name="refundMethod"]', returnForm).forEach(function (r) {
      r.addEventListener('change', function () { syncRefundFields(returnForm, 'return'); });
    });
    qsa('input[name="reason"]', returnForm).forEach(function (r) {
      r.addEventListener('change', function () { syncOtherReason(returnForm, 'return'); });
    });
    returnForm.addEventListener('submit', function (e) {
      var situation = qs('input[name="situation"]:checked', returnForm);
      if (!situation) {
        alert('Vui lòng chọn tình huống bạn đang gặp.');
        e.preventDefault();
        return;
      }
      if (!validateReason(returnForm)) { e.preventDefault(); return; }
      if (!validateRefund(returnForm, returnRefundSection)) { e.preventDefault(); return; }
      /* Bang chung: bat buoc khi hang loi / sai / thieu; toi da 5 anh + 1 video. */
      var evidenceInput = qs('input[name="evidence"]', returnForm);
      var files = evidenceInput ? evidenceInput.files : null;
      var images = 0, videos = 0;
      if (files) {
        for (var i = 0; i < files.length; i++) {
          if (files[i].type.indexOf('image/') === 0) images++;
          else if (files[i].type.indexOf('video/') === 0) videos++;
        }
      }
      if (situation.value === 'RECEIVED_DAMAGED' && (!files || files.length === 0)) {
        alert('Vui lòng đính kèm ít nhất 1 ảnh hoặc video quay lại tình trạng hàng (hàng lỗi / sai / thiếu).');
        e.preventDefault();
        return;
      }
      if (images > 5 || videos > 1) {
        alert('Bằng chứng tối đa 5 ảnh và 1 video.');
        e.preventDefault();
      }
    });
  }
  /* ---------- Modal doi phuong thuc thanh toan ---------- */
  var changePayForm = qs('#changePaymentMethodForm');

  qsa('.js-change-payment-method').forEach(function (btn) {
    btn.addEventListener('click', function () {
      if (!changePayForm) return;
      changePayForm.reset();
      changePayForm.action = '/account/orders/' + btn.dataset.orderId + '/payment-method';
      var code = qs('#changePaymentOrderCode');
      if (code) code.textContent = btn.dataset.orderCode || '—';
      var current = btn.dataset.payMethod || '';
      qsa('input[name="method"]', changePayForm).forEach(function (radio) {
        radio.disabled = radio.value === current;
        radio.checked = false;
      });
      showModal('changePaymentMethodModal');
    });
  });

  if (changePayForm) {
    changePayForm.addEventListener('submit', function (e) {
      var checked = qs('input[name="method"]:checked', changePayForm);
      if (!checked) {
        alert('Vui lòng chọn phương thức thanh toán mới.');
        e.preventDefault();
      }
    });
  }
})();
