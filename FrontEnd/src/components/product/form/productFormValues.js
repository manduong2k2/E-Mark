import { createProductOption, createOptionValue } from './productOptions.js';

function assetUrl(path, baseUrl) {
  if (!path || !baseUrl) return path || null;
  return new URL(path, `${baseUrl.replace(/\/$/, '')}/`).href;
}

// Detail response IDs also identify the values used by the option selectors.
export function createProductFormValues(product, { defaultStatus = '', baseUrl = '' } = {}) {
  return {
    name: product?.name || '',
    description: product?.description || '',
    brandId: product?.brandId || product?.brand?.id || '',
    vendorId: product?.vendorId || product?.vendor?.id || '',
    categoryIds: product?.categoryIds || product?.categories?.map(category => category.id) || [],
    status: product?.status || defaultStatus,
    attributes: (product?.attributes || []).map(attribute => ({
      ...attribute,
      tempId: attribute.id ?? attribute.tempId ?? createProductOption().tempId,
      code: attribute.code || '',
      name: attribute.name || '',
      description: attribute.description || '',
      icon: null,
      iconUrl: assetUrl(attribute.icon, baseUrl),
      values: (attribute.values || []).map(value => ({
        ...value,
        tempId: value.id ?? value.tempId ?? createOptionValue().tempId,
        value: value.value || '',
      })),
    })),
    variants: product?.variants?.length ? product.variants.map(variant => ({
      ...variant,
      tempId: variant.id || variant.tempId || crypto.randomUUID(),
      name: variant.name || '',
      price: variant.price ?? '',
      stock: variant.stock ?? '',
      sku: variant.sku || '',
      images: (variant.images || []).map(image => ({
        type: 'existing',
        id: typeof image === 'string' ? null : image.id,
        url: assetUrl(typeof image === 'string' ? image : image.url, baseUrl),
      })),
      attributeValueIds: (variant.attributeValues || []).map(value => value.id),
    })) : [{
      tempId: crypto.randomUUID(),
      name: '', price: '', stock: '', sku: '', images: [], attributeValueIds: [],
    }],
  };
}
