(() => {
  const initialStock = document.querySelector('#initial-stock');
  const purchaseQuantity = document.querySelector('#purchase-quantity');
  const placeOrderButton = document.querySelector('#place-order');
  const cancelOrderButton = document.querySelector('#cancel-order');
  const resetButton = document.querySelector('#reset-lab');
  const insufficientButton = document.querySelector('#run-insufficient');
  const validation = document.querySelector('#lab-validation');
  const stockOutput = document.querySelector('#stock-value');
  const orderOutput = document.querySelector('#order-value');
  const responseOutput = document.querySelector('#response-value');
  const assertionsOutput = document.querySelector('#assertion-list');

  let stock = 5;
  let order = null;
  let nextOrderId = 1;

  function readWholeNumber(input, label, min) {
    const raw = input.value.trim();
    const value = Number(raw);
    if (!raw || !Number.isInteger(value) || value < min || value > 99) {
      throw new Error(`${label}请输入 ${min}–99 之间的整数。`);
    }
    return value;
  }

  function renderAssertions(results) {
    assertionsOutput.replaceChildren();
    for (const result of results) {
      const item = document.createElement('li');
      item.className = result.passed ? 'assertion-pass' : 'assertion-fail';
      const mark = document.createElement('span');
      mark.className = 'assertion-mark';
      mark.setAttribute('aria-hidden', 'true');
      mark.textContent = result.passed ? '✓' : '×';
      const text = document.createElement('span');
      text.textContent = result.label;
      const value = document.createElement('small');
      value.textContent = result.passed ? '符合预期' : `未符合预期：${result.detail}`;
      item.append(mark, text, value);
      assertionsOutput.append(item);
    }
  }

  function assertState(checks) {
    renderAssertions(checks.map(([label, passed, detail]) => ({ label, passed, detail })));
  }

  function showError(message) {
    validation.textContent = message;
    validation.classList.add('is-visible');
    responseOutput.textContent = '输入无效';
    renderAssertions([{ label: '输入边界校验', passed: false, detail: message }]);
  }

  function clearError() {
    validation.textContent = '';
    validation.classList.remove('is-visible');
  }

  function renderState() {
    stockOutput.textContent = String(stock);
    orderOutput.textContent = order ? `${order.id} · ${order.status}` : '无';
    cancelOrderButton.disabled = !order;
  }

  function placeOrder(stockOverride) {
    clearError();
    try {
      const configuredStock = readWholeNumber(initialStock, '初始库存', 0);
      const quantity = readWholeNumber(purchaseQuantity, '购买数量', 1);
      stock = stockOverride === undefined ? configuredStock : stockOverride;
      order = null;

      if (stock < quantity) {
        responseOutput.textContent = '下单失败 · 库存不足';
        renderState();
        assertState([
          ['库存不足时下单应失败', responseOutput.textContent.includes('失败')],
          ['失败下单后库存应保持不变', stock === configuredStock],
          ['失败下单后不应创建订单', order === null]
        ]);
        return;
      }

      const before = stock;
      stock -= quantity;
      order = { id: `模拟订单-${String(nextOrderId++).padStart(3, '0')}`, quantity, status: '已创建' };
      responseOutput.textContent = '下单成功 · 201（模拟）';
      renderState();
      assertState([
        ['有足够库存时下单应成功', order.status === '已创建'],
        ['成功下单应按购买数量扣减库存', stock === before - quantity],
        ['成功下单应创建一笔订单', order !== null]
      ]);
    } catch (error) {
      showError(error.message);
    }
  }

  function cancelOrder() {
    clearError();
    if (!order) {
      showError('当前没有可取消的模拟订单。');
      return;
    }
    if (order.status === '已取消') {
      responseOutput.textContent = '取消请求被拒绝 · 订单已取消';
      renderState();
      assertState([
        ['重复取消应被拒绝', responseOutput.textContent.includes('拒绝')],
        ['重复取消不得再次恢复库存', stock === Number(stockOutput.textContent)]
      ]);
      return;
    }

      const before = stock;
      const cancelledOrder = { ...order };
      stock += cancelledOrder.quantity;
      cancelledOrder.status = '已取消';
      order = cancelledOrder;
    responseOutput.textContent = '取消成功 · 库存已恢复（模拟）';
    renderState();
    assertState([
      ['首次取消应更新订单状态', order.status === '已取消'],
      ['首次取消应恢复本单库存', stock === before + order.quantity]
    ]);
  }

  function resetLab() {
    clearError();
    try {
      stock = readWholeNumber(initialStock, '初始库存', 0);
      readWholeNumber(purchaseQuantity, '购买数量', 1);
      order = null;
      responseOutput.textContent = '已重置 · 等待操作';
      renderState();
      assertionsOutput.innerHTML = '<li class="assertion-idle">执行操作后，这里会显示逐项检查结果。</li>';
    } catch (error) {
      showError(error.message);
    }
  }

  placeOrderButton.addEventListener('click', () => placeOrder());
  cancelOrderButton.addEventListener('click', cancelOrder);
  resetButton.addEventListener('click', resetLab);
  insufficientButton.addEventListener('click', () => {
    try {
      const quantity = readWholeNumber(purchaseQuantity, '购买数量', 1);
      placeOrder(Math.max(0, quantity - 1));
    } catch (error) {
      showError(error.message);
    }
  });
  initialStock.addEventListener('input', clearError);
  purchaseQuantity.addEventListener('input', clearError);

  renderState();
})();
