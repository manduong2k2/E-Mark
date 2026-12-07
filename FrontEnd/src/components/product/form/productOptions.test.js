import test from 'node:test';
import assert from 'node:assert/strict';
import { createProductOption, createOptionValue, retainOptionSelections, selectOptionValue, validateProductOptions } from './productOptions.js';
import { buildProductFormData } from './productFormData.js';

function option(code = 'color', values = ['Red', 'Blue']) {
  return {
    ...createProductOption(), code, name: code,
    values: values.map(value => ({ ...createOptionValue(), value })),
  };
}

test('tempIds are safe integers and unique across options and values', () => {
  const attributes = Array.from({ length: 20 }, () => option());
  const ids = attributes.flatMap(attribute => [attribute.tempId, ...attribute.values.map(value => value.tempId)]);
  assert.ok(ids.every(Number.isSafeInteger));
  assert.equal(new Set(ids).size, ids.length);
});

test('deleting an option value prunes selections and preserves the remaining option', () => {
  const color = option();
  const size = option('size', ['S']);
  const redId = color.values[0].tempId;
  const blueId = color.values[1].tempId;
  const sizeId = size.values[0].tempId;
  const variants = [{ sku: 'RED-S', attributeValueIds: [redId, sizeId] }, { sku: 'BLUE-S', attributeValueIds: [blueId, sizeId] }];
  const remaining = [{ ...color, values: [color.values[1]] }, size];
  assert.deepEqual(retainOptionSelections(variants, remaining).map(variant => variant.attributeValueIds), [[sizeId], [blueId, sizeId]]);
  assert.deepEqual(retainOptionSelections(variants, [size]).map(variant => variant.attributeValueIds), [[sizeId], [sizeId]]);
  assert.deepEqual(variants[0].attributeValueIds, [redId, sizeId]);
});

test('changing a selection replaces only the value belonging to that option', () => {
  const color = option();
  const selected = [color.values[0].tempId, 999];
  assert.deepEqual(selectOptionValue(selected, color, String(color.values[1].tempId)), [999, color.values[1].tempId]);
  assert.deepEqual(selectOptionValue(selected, color, ''), [999]);
});

test('validation requires names, unique codes and values, and complete variant selections', () => {
  const color = option();
  const validVariant = { attributeValueIds: [color.values[0].tempId] };
  assert.deepEqual(validateProductOptions([color], [validVariant]), {});
  assert.deepEqual(validateProductOptions([], [{}]), {});
  assert.ok(validateProductOptions([color], [{}]).variant_0_attributeValueIds);
  assert.ok(validateProductOptions([color], [{ attributeValueIds: color.values.map(value => value.tempId) }]).variant_0_attributeValueIds);
  const duplicate = { ...color, code: ' COLOR ', values: color.values.map(value => ({ ...value, value: 'Red' })) };
  const errors = validateProductOptions([color, duplicate], []);
  assert.ok(errors['attributes[1].code']);
  assert.ok(errors['attributes[1].values[1].value']);
  const blank = validateProductOptions([createProductOption()], []);
  assert.ok(blank['attributes[0].name']);
  assert.ok(blank['attributes[0].code']);
  assert.ok(blank['attributes[0].values[0].value']);
});

test('optional icon accepts images and rejects oversized or non-image files', () => {
  const attribute = option();
  assert.deepEqual(validateProductOptions([attribute], []), {});
  attribute.icon = { type: 'text/plain', size: 10 };
  assert.ok(validateProductOptions([attribute], [])['attributes[0].icon']);
  attribute.icon = { type: 'image/png', size: 5 * 1024 * 1024 + 1 };
  assert.ok(validateProductOptions([attribute], [])['attributes[0].icon']);
});

test('create multipart sends selected option codes and values, with icons and variant images', () => {
  const color = option();
  const size = option('size', ['S', 'M']);
  color.icon = new File(['icon'], 'color.png', { type: 'image/png' });
  color.description = ' Color swatch ';
  color.code = ' color ';
  color.values[0].value = ' Red ';
  const image = new File(['photo'], 'red.png', { type: 'image/png' });
  const fd = buildProductFormData({
    name: 'Shirt', brandId: 'brand-id', attributes: [color, size],
    variants: [{ name: 'Red / S', sku: 'RED-S', price: 10, stock: 2,
      attributeValueIds: [size.values[0].tempId, color.values[0].tempId], images: [{ type: 'new', file: image }] }],
  });
  assert.equal(fd.get('attributes[0].code'), 'color');
  assert.equal(fd.get('attributes[0].description'), 'Color swatch');
  assert.equal(fd.get('attributes[0].values[0].value'), 'Red');
  assert.equal(fd.get('variants[0].attributeValues[color]'), 'Red');
  assert.equal(fd.get('variants[0].attributeValues[size]'), 'S');
  assert.ok([...fd.keys()].every(key => !key.includes('tempId') && !key.includes('attributeValueIds')));
  assert.equal(fd.get('attributes[0].icon'), color.icon);
  assert.equal(fd.get('attributes[1].icon'), null);
  assert.equal(fd.get('variants[0].images'), image);
});

test('create multipart maps all four color and RAM combinations to their selected values', () => {
  const color = option('color', ['Black', 'White']);
  const ram = option('ram', ['8GB', '12GB']);
  const combinations = [[0, 0], [0, 1], [1, 0], [1, 1]];
  const variants = combinations.map(([colorIndex, ramIndex], index) => ({
    name: `Variant ${index}`, sku: `SKU-${index}`, price: 10, stock: 1, images: [],
    attributeValueIds: [ram.values[ramIndex].tempId, color.values[colorIndex].tempId],
  }));
  const fd = buildProductFormData({ attributes: [color, ram], variants });
  combinations.forEach(([colorIndex, ramIndex], index) => {
    assert.equal(fd.get(`variants[${index}].attributeValues[color]`), color.values[colorIndex].value);
    assert.equal(fd.get(`variants[${index}].attributeValues[ram]`), ram.values[ramIndex].value);
  });
  assert.equal([...fd.keys()].filter(key => key.includes('.attributeValues[')).length, 8);
});

test('edit multipart sends option snapshots, selections and retained image IDs', () => {
  const color = option();
  const fd = buildProductFormData({ attributes: [color], variants: [{
    id: 'variant-id', name: 'Variant', sku: 'SKU', price: 10, stock: 2, attributeValueIds: [color.values[0].tempId],
    images: [{ type: 'existing', id: 'image-id', url: '/image.png' }],
  }] }, { keepExistingImages: true });
  assert.equal(fd.get('variants[0].images[0].id'), 'image-id');
  assert.equal(fd.get('replaceAttributes'), 'true');
  assert.equal(fd.get('attributes[0].code'), 'color');
  assert.equal(fd.get('variants[0].attributeValues[color]'), 'Red');
  assert.ok([...fd.keys()].every(key => !key.includes('attributeValueIds')));
});

test('edit explicitly removes every option even though multipart cannot encode an empty list', () => {
  const fd = buildProductFormData({ attributes: [], variants: [] }, { keepExistingImages: true });
  assert.equal(fd.get('replaceAttributes'), 'true');
  assert.ok([...fd.keys()].every(key => !key.startsWith('attributes[')));
});

test('edit removes an existing option icon without sending its saved URL as a file', () => {
  const color = { ...option(), id: 120, iconUrl: null, removeIcon: true };
  const fd = buildProductFormData({ attributes: [color], variants: [] }, { keepExistingImages: true });
  assert.equal(fd.get('attributes[0].id'), '120');
  assert.equal(fd.get('attributes[0].removeIcon'), 'true');
  assert.equal(fd.get('attributes[0].icon'), null);
});
