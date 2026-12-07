import { purchaseOptions } from './purchaseOptions';
import './ProductOptionPicker.css';

export default function ProductOptionPicker({ product, selectedVariant, onChange, disabled }) {
  return purchaseOptions(product, selectedVariant).map(group => (
    <fieldset key={group.id} className="purchase-option-group" disabled={disabled}>
      <legend>{group.name}</legend>
      <div className="purchase-option-values">
        {group.options.map(option => (
          <button key={option.id ?? 'unspecified'} type="button"
            aria-pressed={option.selected} disabled={!option.variant}
            onClick={() => onChange(option.variant)}>
            {option.label}
          </button>
        ))}
      </div>
    </fieldset>
  ));
}
