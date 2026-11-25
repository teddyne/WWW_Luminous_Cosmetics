(function () {
  var btn = document.getElementById('aiGenerateBtn');
  var status = document.getElementById('aiContentStatus');
  if (!btn || !status) return;

  function val(id) {
    var el = document.getElementById(id);
    return el ? el.value.trim() : '';
  }

  function currentDescription() {
    if (typeof tinymce !== 'undefined') {
      var editor = tinymce.get('productDescription');
      if (editor) return editor.getContent();
    }
    return val('productDescription');
  }

  function setDescription(html) {
    if (typeof tinymce !== 'undefined') {
      var editor = tinymce.get('productDescription');
      if (editor) {
        editor.setContent(html);
        return;
      }
    }
    var textarea = document.getElementById('productDescription');
    if (textarea) textarea.value = html;
  }

  function setStatus(text, kind) {
    status.textContent = text;
    status.className = 'ai-content-status' + (kind ? ' ' + kind : '');
  }

  btn.addEventListener('click', function () {
    var name = val('productName');
    if (!name) {
      setStatus('Bạn nhập tên sản phẩm trước đã nhé.', 'error');
      document.getElementById('productName').focus();
      return;
    }
    var description = currentDescription();
    if (description) {
      if (!confirm('Ô mô tả chi tiết đã có nội dung. AI sẽ viết nội dung mới thay thế, bạn có muốn tiếp tục không?')) return;
    }
    var categorySelect = document.getElementById('productCategory');
    var category = categorySelect && categorySelect.selectedIndex > 0
      ? categorySelect.options[categorySelect.selectedIndex].text : '';
    var skinTypes = Array.from(document.querySelectorAll('input[name="suitableSkinTypes"]:checked'))
      .map(function (checkbox) {
        var label = document.querySelector('label[for="' + checkbox.id + '"]');
        return label ? label.textContent.trim() : checkbox.value;
      }).join(', ');
    var firstVariant = document.querySelector('#variantRows .variant-row');
    var size = '';
    var price = '';
    if (firstVariant) {
      var sizeInput = firstVariant.querySelector('input[name$=".size"]');
      var priceInput = firstVariant.querySelector('input[name$=".price"]');
      if (sizeInput) size = sizeInput.value.trim();
      if (priceInput) price = priceInput.value.trim();
    }
    var token = document.querySelector('input[name="_csrf"]');
    var headers = { 'Content-Type': 'application/json' };
    if (token) headers['X-CSRF-TOKEN'] = token.value;

    btn.disabled = true;
    setStatus('AI đang viết nội dung, chờ chút nhé...', '');
    fetch('/admin/products/ai-content', {
      method: 'POST',
      headers: headers,
      body: JSON.stringify({
        mode: 'full',
        name: name,
        brand: val('productBrand'),
        category: category,
        ingredients: val('productIngredients'),
        skinTypes: skinTypes,
        benefits: val('productBenefits'),
        size: size,
        price: price,
        currentDescription: description,
        currentUsageInstructions: val('productUsage')
      })
    })
      .then(function (response) {
        return response.json().then(function (data) {
          return { ok: response.ok && data.ok, data: data };
        });
      })
      .then(function (result) {
        if (!result.ok) throw new Error(result.data.error || 'AI viết nội dung thất bại, bạn thử lại nhé.');
        setDescription(result.data.descriptionHtml || '');
        if (result.data.usageInstructions) {
          document.getElementById('productUsage').value = result.data.usageInstructions;
        }
        setStatus('Đã điền nội dung bằng AI. Bạn kiểm tra và sửa lại từng phần trước khi bấm Lưu nhé.', 'ok');
      })
      .catch(function (error) {
        setStatus(error.message || 'AI viết nội dung thất bại, bạn thử lại nhé.', 'error');
      })
      .finally(function () {
        btn.disabled = false;
      });
  });
})();
