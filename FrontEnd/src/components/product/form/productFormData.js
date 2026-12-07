// Multipart body for POST /api/products and PUT /api/products/:id from ProductForm's values.
// Field names follow the Spring binding of CreateProductRequest / UpdateProductRequest
// (variants[0].name, variants[0].images[0].id, ...).

export function buildProductFormData(formData, { keepExistingImages = false } = {}) {
  const fd = new FormData();
  ['name', 'description', 'brandId', 'vendorId', 'status'].forEach(key => fd.append(key, formData[key] ?? ''));
  formData.categoryIds?.forEach(id => fd.append('categoryIds', id));

  if (keepExistingImages) fd.append('replaceAttributes', 'true');
  formData.attributes?.forEach((attribute, index) => {
    const path = `attributes[${index}]`;
    if (keepExistingImages && attribute.id != null) fd.append(`${path}.id`, attribute.id);
    fd.append(`${path}.code`, attribute.code.trim());
    fd.append(`${path}.name`, attribute.name.trim());
    fd.append(`${path}.description`, attribute.description?.trim() ?? '');
    if (attribute.icon) fd.append(`${path}.icon`, attribute.icon);
    if (keepExistingImages && attribute.removeIcon) fd.append(`${path}.removeIcon`, 'true');
    attribute.values.forEach((value, valueIndex) => {
      if (keepExistingImages && value.id != null) fd.append(`${path}.values[${valueIndex}].id`, value.id);
      fd.append(`${path}.values[${valueIndex}].value`, value.value.trim());
    });
  });

  formData.variants?.forEach((variant, idx) => {
    fd.append(`variants[${idx}].id`, variant.id ?? '');
    fd.append(`variants[${idx}].name`, variant.name);
    fd.append(`variants[${idx}].price`, variant.price);
    fd.append(`variants[${idx}].stock`, variant.stock);
    fd.append(`variants[${idx}].sku`, variant.sku);
    const selectedIds = new Set(variant.attributeValueIds || []);
    formData.attributes?.forEach(attribute => {
      const selectedValue = attribute.values.find(value => selectedIds.has(value.tempId));
      if (selectedValue) {
        fd.append(`variants[${idx}].attributeValues[${attribute.code.trim()}]`, selectedValue.value.trim());
      }
    });

    if (keepExistingImages) {
      variant.images?.forEach((img, imgIdx) => {
        fd.append(`variants[${idx}].images[${imgIdx}].id`, img.type === 'existing' ? (img.id ?? '') : '');
        if (img.type === 'new' && img.file) {
          fd.append(`variants[${idx}].images[${imgIdx}].file`, img.file);
        }
      });
    } else {
      variant.images?.forEach(img => {
        if (img.type === 'new' && img.file) fd.append(`variants[${idx}].images`, img.file);
      });
    }
  });

  return fd;
}

/** ProductForm's onSubmit result for a failed save: { message, errors } (field errors are bound in the form). */
export const productSaveError = (data, fallback) => ({
  message: data?.message || fallback,
  errors: data?.errors || {},
});
