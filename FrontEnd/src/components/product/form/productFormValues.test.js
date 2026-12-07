import test from 'node:test';
import assert from 'node:assert/strict';
import { createProductFormValues } from './productFormValues.js';
import { validateProductOptions } from './productOptions.js';
import { buildProductFormData } from './productFormData.js';

function detailProduct() {
  return {
    id: 'product-id', name: 'iPhone 16 Pro Max',
    brand: { id: 'apple-id' }, vendor: { id: 'vendor-id' },
    categories: [{ id: 'smartphones-id' }], status: 'PUBLISHED',
    attributes: [
      { id: 121, code: 'ram', name: 'RAM', description: null,
        icon: 'uploads/ram.png', values: [{ id: 192, value: '12GB' }, { id: 191, value: '8GB' }] },
      { id: 120, code: 'color', name: 'Color', description: 'Color swatch',
        icon: 'https://cdn.example.com/color.png', values: [{ id: 190, value: 'White' }, { id: 189, value: 'Black' }] },
    ],
    variants: [
      ['Black / 8GB', 189, 191], ['Black / 12GB', 189, 192],
      ['White / 8GB', 190, 191], ['White / 12GB', 190, 192],
    ].map(([name, colorId, ramId], index) => ({
      id: `variant-${index}`, name, sku: `SKU-${index}`, price: 0, stock: 0,
      images: [{ id: `image-${index}`, url: `/uploads/variant-${index}.jpg` }],
      attributeValues: [{ id: colorId }, { id: ramId }],
    })),
  };
}

test('detail data fills all variant selections by value ID despite different array orders', () => {
  const values = createProductFormValues(detailProduct(), { baseUrl: 'http://localhost:8083' });
  assert.equal(values.brandId, 'apple-id');
  assert.equal(values.vendorId, 'vendor-id');
  assert.deepEqual(values.categoryIds, ['smartphones-id']);
  assert.equal(values.status, 'PUBLISHED');
  assert.deepEqual(validateProductOptions(values.attributes, values.variants), {});
  const selections = values.variants.map(variant => Object.fromEntries(values.attributes.map(attribute => [
    attribute.code, attribute.values.find(value => variant.attributeValueIds.includes(value.tempId)).value,
  ])));
  assert.deepEqual(selections, [
    { color: 'Black', ram: '8GB' }, { color: 'Black', ram: '12GB' },
    { color: 'White', ram: '8GB' }, { color: 'White', ram: '12GB' },
  ]);
  assert.equal(values.variants[0].price, 0);
  assert.equal(values.variants[0].stock, 0);
});

test('saved icons remain URLs and edit submissions preserve image IDs without re-uploading icons', () => {
  const values = createProductFormValues(detailProduct(), { baseUrl: 'http://localhost:8083/' });
  assert.equal(values.attributes[0].icon, null);
  assert.equal(values.attributes[0].iconUrl, 'http://localhost:8083/uploads/ram.png');
  assert.equal(values.attributes[1].iconUrl, 'https://cdn.example.com/color.png');
  assert.equal(values.attributes[0].description, '');
  assert.deepEqual(values.variants[0].images, [{
    type: 'existing', id: 'image-0', url: 'http://localhost:8083/uploads/variant-0.jpg',
  }]);
  const fd = buildProductFormData(values, { keepExistingImages: true });
  assert.equal(fd.get('variants[0].id'), 'variant-0');
  assert.equal(fd.get('variants[0].images[0].id'), 'image-0');
  assert.equal(fd.get('attributes[0].id'), '121');
  assert.equal(fd.get('attributes[0].values[0].id'), '192');
  assert.equal(fd.get('attributes[0].icon'), null);
  assert.equal(fd.get('variants[0].attributeValues[ram]'), '8GB');
  assert.equal(fd.get('variants[0].attributeValues[color]'), 'Black');
});

test('changing initialized form values does not mutate the detail response', () => {
  const product = detailProduct();
  const values = createProductFormValues(product);
  values.attributes[0].values[0].value = 'Changed';
  values.variants[0].attributeValueIds.pop();
  values.variants[0].images[0].url = '/changed.png';
  assert.equal(product.attributes[0].values[0].value, '12GB');
  assert.equal(product.variants[0].attributeValues.length, 2);
  assert.equal(product.variants[0].images[0].url, '/uploads/variant-0.jpg');
});

test('new and older products initialize without option data', () => {
  const fresh = createProductFormValues(undefined, { defaultStatus: 'DRAFT' });
  assert.equal(fresh.status, 'DRAFT');
  assert.deepEqual(fresh.attributes, []);
  assert.equal(fresh.variants.length, 1);
  assert.deepEqual(fresh.variants[0].attributeValueIds, []);
  const older = createProductFormValues({ variants: [{ id: 'old-variant', images: ['/old.jpg'] }] });
  assert.deepEqual(older.attributes, []);
  assert.deepEqual(older.variants[0].attributeValueIds, []);
  assert.equal(older.variants[0].images[0].url, '/old.jpg');
});
