import { useEffect, useRef, useState } from 'react';
import { productService } from '../../../services/productService';
import { showError } from '../../master/popup';

export function useProductVariantPopup() {
  const [product, setProduct] = useState(null);
  const [loadingId, setLoadingId] = useState(null);
  const latestRequest = useRef(0);
  useEffect(() => () => { latestRequest.current++; }, []);

  async function open({ id }) {
    const request = ++latestRequest.current;
    setLoadingId(id);
    try {
      const response = await productService.getById(id, { silent: true });
      if (request !== latestRequest.current) return;
      if (!response.ok || response.data?.data?.id !== id) {
        throw new Error(response.data?.message || 'Unable to load product options.');
      }
      setProduct(response.data.data);
    } catch (error) {
      if (request === latestRequest.current) showError(error.message || 'Unable to load product options.');
    } finally {
      if (request === latestRequest.current) setLoadingId(null);
    }
  }

  return { product, loadingId, open, close: () => setProduct(null) };
}
