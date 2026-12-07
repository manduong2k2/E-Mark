import { useEffect, useState } from 'react';
import { createProductOption, createOptionValue } from './productOptions';
import OptionIconUpload from './OptionIconUpload';

function OptionSummary({ attribute }) {
  const [preview, setPreview] = useState(null);
  const imageUrl = attribute.icon ? (preview?.file === attribute.icon ? preview.url : null) : attribute.iconUrl;

  useEffect(() => {
    if (!attribute.icon) return;
    const reader = new FileReader();
    reader.onload = () => setPreview({ file: attribute.icon, url: reader.result });
    reader.readAsDataURL(attribute.icon);
    return () => {
      if (reader.readyState === FileReader.LOADING) reader.abort();
    };
  }, [attribute.icon]);

  return (
    <div className="product-option-summary">
      <dl className="product-option-summary-column">
        <div>
          <dt>Option Name</dt>
          <dd>{attribute.name.trim() || 'Not entered'}</dd>
        </div>
        <div>
          <dt>Description</dt>
          <dd>{attribute.description.trim() || 'No description'}</dd>
        </div>
        <div>
          <dt>Icon</dt>
          <dd className="product-option-summary-icon">
            {imageUrl && (
              <img src={imageUrl} alt={`Icon for ${attribute.name.trim() || 'option'}`} />
            )}
            <span>{attribute.icon?.name || attribute.iconUrl?.split('/').pop() || 'No icon'}</span>
          </dd>
        </div>
      </dl>
      <dl className="product-option-summary-column">
        <div>
          <dt>Option Code</dt>
          <dd>{attribute.code.trim() || 'Not entered'}</dd>
        </div>
        <div>
          <dt>Values ({attribute.values.length})</dt>
          <dd className="product-option-summary-values">
            {attribute.values.map((item, index) => (
              <span className="product-option-summary-value" key={item.tempId}>
                {item.value.trim() || `Value ${index + 1} (empty)`}
              </span>
            ))}
          </dd>
        </div>
      </dl>
    </div>
  );
}

export default function ProductOptionsEditor({ attributes, onChange, errors, disabled, readOnly = false }) {
  const [collapsedOptions, setCollapsedOptions] = useState(new Set());
  const toggleOption = tempId => {
    setCollapsedOptions(previous => {
      const next = new Set(previous);
      if (next.has(tempId)) next.delete(tempId);
      else next.add(tempId);
      return next;
    });
  };
  const updateOption = (index, changes) => {
    onChange(attributes.map((attribute, i) => i === index ? { ...attribute, ...changes } : attribute));
  };
  const error = path => errors[path] && <span id={`${path}-error`} className="error-message" role="alert">{errors[path]}</span>;

  return (
    <section className="form-section product-options" aria-labelledby="product-options-heading">
      <div className="section-header">
        <div>
          <h3 className="section-title" id="product-options-heading">
            <i className="fa-solid fa-sliders" aria-hidden="true"></i> Product Options
          </h3>
          <p className="section-subtitle">{readOnly
            ? 'Saved options and variant selections are read-only.'
            : 'Add options such as Color or Size, then choose a value for each variant.'}</p>
        </div>
        {!readOnly && <button type="button" className="btn btn-secondary btn-sm" disabled={disabled}
          onClick={() => onChange([...attributes, createProductOption()])}>
          <i className="fa-solid fa-plus" aria-hidden="true"></i> Add Option
        </button>}
      </div>
      {error('attributes')}
      {!attributes.length && <p className="empty-message">{readOnly
        ? 'This product has no saved options.'
        : 'No options yet. Add an option if your variants differ by color, size, or another feature.'}</p>}
      <div className="product-option-list">
        {attributes.map((attribute, index) => {
          const path = `attributes[${index}]`;
          const fieldId = field => `product-option-${attribute.tempId}-${field}`;
          const collapsed = !readOnly && collapsedOptions.has(attribute.tempId);
          const optionErrors = Object.entries(errors).filter(([key, message]) =>
            message && (key === path || key.startsWith(`${path}.`)));
          return (
            <fieldset key={attribute.tempId} className={`product-option-card${collapsed ? ' is-collapsed' : ''}`} disabled={disabled || readOnly}>
              <legend>Option {index + 1}{attribute.name.trim() ? `: ${attribute.name}` : ''}</legend>
              {collapsed && (
                <>
                  <OptionSummary attribute={attribute} />
                  {optionErrors.length > 0 && (
                    <div className="product-option-summary-errors" role="alert">
                      <span className="error-message">Expand this option to fix the following:</span>
                      {optionErrors.map(([key, message]) => (
                        <span className="error-message" key={key}>{message}</span>
                      ))}
                    </div>
                  )}
                </>
              )}
              <div id={fieldId('content')} hidden={collapsed}>
                <div className="form-grid form-grid-2col">
                  <div className="form-group">
                    <label className="form-label" htmlFor={fieldId('name')}>Option Name <span className="required">*</span></label>
                    <input id={fieldId('name')} className={`form-input ${errors[`${path}.name`] ? 'error' : ''}`}
                      value={attribute.name} maxLength={100} placeholder="e.g. Color"
                      aria-invalid={Boolean(errors[`${path}.name`])}
                      aria-describedby={errors[`${path}.name`] ? `${path}.name-error` : undefined}
                      onChange={e => updateOption(index, { name: e.target.value })} />
                    {error(`${path}.name`)}
                  </div>
                  <div className="form-group">
                    <label className="form-label" htmlFor={fieldId('code')}>Option Code <span className="required">*</span></label>
                    <input id={fieldId('code')} className={`form-input ${errors[`${path}.code`] ? 'error' : ''}`}
                      value={attribute.code} maxLength={100} placeholder="e.g. color"
                      aria-invalid={Boolean(errors[`${path}.code`])}
                      aria-describedby={errors[`${path}.code`] ? `${path}.code-error` : undefined}
                      onChange={e => updateOption(index, { code: e.target.value })} />
                    {error(`${path}.code`)}
                  </div>
                  <div className="form-group form-group-full">
                    <label className="form-label" htmlFor={fieldId('description')}>Description <span className="product-option-optional">Optional</span></label>
                    <textarea id={fieldId('description')} className={`form-textarea ${errors[`${path}.description`] ? 'error' : ''}`}
                      value={attribute.description} rows={2} maxLength={500} placeholder="Describe this option"
                      onChange={e => updateOption(index, { description: e.target.value })} />
                    {error(`${path}.description`)}
                  </div>
                  <div className="form-group form-group-full">
                    <label className="form-label" htmlFor={readOnly ? undefined : fieldId('icon')}>Icon {!readOnly && <span className="product-option-optional">Optional · image up to 5MB</span>}</label>
                    {readOnly ? (
                      <div className="product-option-summary-icon">
                        {attribute.iconUrl ? <img src={attribute.iconUrl} alt={`Icon for ${attribute.name || 'option'}`} /> : <span>No icon</span>}
                      </div>
                    ) : <OptionIconUpload id={fieldId('icon')} file={attribute.icon} existingUrl={attribute.iconUrl}
                      optionName={attribute.name.trim() || `option ${index + 1}`}
                      error={errors[`${path}.icon`]} disabled={disabled}
                      onChange={icon => updateOption(index, { icon, iconUrl: null, removeIcon: !icon })} />}
                  </div>
                </div>
                <div className="product-option-values">
                  <div className="product-option-values-heading">
                    <span className="form-label">Values <span className="required">*</span></span>
                    {!readOnly && <button type="button" className="btn btn-secondary btn-sm"
                      aria-label={`Add value to option ${index + 1}`}
                      onClick={() => updateOption(index, { values: [...attribute.values, createOptionValue()] })}>
                      <i className="fa-solid fa-plus" aria-hidden="true"></i> Add Value
                    </button>}
                  </div>
                  {error(`${path}.values`)}
                  {attribute.values.map((item, valueIndex) => {
                    const valuePath = `${path}.values[${valueIndex}].value`;
                    return (
                      <div className="product-option-value" key={item.tempId}>
                        <div className="form-group">
                          <label className="form-label" htmlFor={`product-option-value-${item.tempId}`}>Value {valueIndex + 1}</label>
                          <input id={`product-option-value-${item.tempId}`} value={item.value} maxLength={255}
                            placeholder={attribute.name ? `${attribute.name} value` : 'e.g. Red'}
                            className={`form-input ${errors[valuePath] ? 'error' : ''}`}
                            aria-invalid={Boolean(errors[valuePath])}
                            aria-describedby={errors[valuePath] ? `${valuePath}-error` : undefined}
                            onChange={e => updateOption(index, { values: attribute.values.map(value =>
                              value.tempId === item.tempId ? { ...value, value: e.target.value } : value) })} />
                          {error(valuePath)}
                        </div>
                        {!readOnly && <button type="button" className="btn btn-danger btn-sm"
                          disabled={attribute.values.length === 1}
                          title={attribute.values.length === 1 ? 'At least one value is required' : 'Remove value'}
                          aria-label={`Remove value ${valueIndex + 1} from option ${index + 1}`}
                          onClick={() => updateOption(index, { values: attribute.values.filter(value => value.tempId !== item.tempId) })}>
                          <i className="fa-solid fa-trash-can" aria-hidden="true"></i>
                        </button>}
                      </div>
                    );
                  })}
                </div>
              </div>
              {!readOnly && <div className="product-option-footer">
                <button type="button" className="btn btn-danger btn-sm"
                  aria-label={`Remove option ${index + 1}`}
                  onClick={() => onChange(attributes.filter((_, i) => i !== index))}>
                  <i className="fa-solid fa-trash-can" aria-hidden="true"></i>
                </button>
                <button type="button" className="btn btn-secondary btn-sm product-option-toggle"
                  aria-label={`${collapsed ? 'Expand' : 'Collapse'} option ${index + 1}`}
                  aria-expanded={!collapsed} aria-controls={fieldId('content')}
                  onClick={() => toggleOption(attribute.tempId)}>
                  <i className={`fa-solid fa-chevron-${collapsed ? 'down' : 'up'}`} aria-hidden="true"></i>
                </button>
              </div>}
            </fieldset>
          );
        })}
      </div>
    </section>
  );
}
