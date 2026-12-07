import test from 'node:test';
import assert from 'node:assert/strict';
import { initialVariant, purchaseOptions } from './purchaseOptions.js';

const color = { id: 1, name: 'Color', values: [{ id: 10, value: 'Black' }, { id: 11, value: 'White' }] };
const size = { id: 2, name: 'Size', values: [{ id: 20, value: 'S' }, { id: 21, value: 'M' }] };
const variant = (sku, stock, values) => ({ id: sku, sku, stock, attributeValues: values });
const blackS = variant('BLACK-S', 0, [color.values[0], size.values[0]]);
const whiteM = variant('WHITE-M', 3, [size.values[1], color.values[1]]);
const product = { attributes: [color, size], variants: [blackS, whiteM] };

test('keeps the preferred ID from the detail page, otherwise prefers stock', () => {
  assert.equal(initialVariant(product.variants, blackS.id), blackS);
  assert.equal(initialVariant(product.variants), whiteM);
  assert.equal(initialVariant([]), null);
});

test('changing color reaches a real combination even when the two SKUs share no values', () => {
  const [colors, sizes] = purchaseOptions(product, blackS);
  assert.equal(colors.options[1].variant, whiteM);
  assert.equal(sizes.options[1].variant, null);
  assert.equal(purchaseOptions(product, whiteM)[1].options[1].selected, true);
});

test('preserves the chosen size when it also exists in the next color', () => {
  const whiteS = variant('WHITE-S', 5, [color.values[1], size.values[0]]);
  const options = purchaseOptions({ ...product, variants: [...product.variants, whiteS] }, blackS);
  assert.equal(options[0].options[1].variant, whiteS);
});

test('retains access to partial selections and legacy SKUs without options', () => {
  const unspecified = variant('STANDARD', 2, []);
  const other = variant('PLUS', 1, []);
  const groups = purchaseOptions({ ...product, variants: [unspecified, whiteM] }, whiteM);
  assert.equal(groups[0].options.find(option => option.id == null).variant, unspecified);
  assert.deepEqual(purchaseOptions({ variants: [unspecified] }, unspecified), []);
  const [sku] = purchaseOptions({ variants: [unspecified, other] }, unspecified);
  assert.deepEqual(sku.options.map(option => option.variant), [unspecified, other]);
});
