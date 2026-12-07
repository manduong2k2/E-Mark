export function initialVariant(variants = [], preferredId) {
  return variants.find(variant => variant.id === preferredId)
    ?? variants.find(variant => variant.stock > 0) ?? variants[0] ?? null;
}

export function purchaseOptions(product, selectedVariant) {
  if (!selectedVariant) return [];

  const variants = product.variants;
  const valueGroups = new Map();
  for (const attribute of product.attributes ?? []) {
    for (const value of attribute.values ?? []) valueGroups.set(value.id, attribute.id);
  }
  const choices = new Map(variants.map(variant => [variant.id, new Map(
    (variant.attributeValues ?? []).map(value => [valueGroups.get(value.id), value.id])
  )]));
  const current = choices.get(selectedVariant.id);
  let candidates = variants;
  const groups = [];

  for (const attribute of product.attributes ?? []) {
    const selected = current.get(attribute.id);
    const values = attribute.values ?? [];
    if (!values.length || !variants.some(v => choices.get(v.id).has(attribute.id))) continue;
    const options = [...values];
    if (variants.some(v => !choices.get(v.id).has(attribute.id))) {
      options.push({ id: undefined, value: 'Not specified' });
    }
    groups.push({
      id: attribute.id,
      name: attribute.name,
      options: options.map(value => {
        const matching = candidates.filter(v => choices.get(v.id).get(attribute.id) === value.id);
        // Keep other option values when the resulting combination exists.
        const sameOthers = matching.find(v => (product.attributes ?? []).every(other =>
          other.id === attribute.id || choices.get(v.id).get(other.id) === current.get(other.id)));
        return { id: value.id, label: value.value, selected: selected === value.id,
          variant: sameOthers ?? initialVariant(matching) };
      }),
    });
    // Later groups may only offer combinations consistent with the choices above them.
    candidates = candidates.filter(v => choices.get(v.id).get(attribute.id) === selected);
  }
  if (candidates.length > 1) {
    groups.push({ id: 'sku', name: 'SKU', options: candidates.map(variant => ({
      id: variant.id, label: variant.sku, selected: variant.id === selectedVariant.id, variant,
    })) });
  }
  return groups;
}
