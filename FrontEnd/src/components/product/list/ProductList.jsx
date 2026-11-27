// src/components/product/ProductList.jsx
import { useEffect, useState } from 'react';
import ProductCard from '../card/ProductCard';
import ProductVariantPopup from '../popup/ProductVariantPopup';
import { productService } from '../../../services/productService';
import './ProductList.css';

// Stable empty array to prevent reference changes
const EMPTY_ARRAY = [];

function ProductList({ categoryIds = EMPTY_ARRAY, brandId = null, searchQuery: initialSearchQuery = '', vendorId = null }) {
  const [products, setProducts] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState(null);
  const searchQuery = initialSearchQuery;
  const categoryKey = JSON.stringify([...new Set(categoryIds)].sort());
  const filterKey = JSON.stringify([categoryKey, brandId, vendorId, searchQuery]);
  const [previousFilterKey, setPreviousFilterKey] = useState(filterKey);
  const [sortBy, setSortBy] = useState('updatedAt');
  const [sortOrder, setSortOrder] = useState('desc');
  const [selectedProduct, setSelectedProduct] = useState(null);
  const [pagination, setPagination] = useState({
    currentPage: 0,
    pageSize: 16,
    totalElements: 0,
    totalPages: 0,
    hasNext: false,
    hasPrevious: false,
  });

  // Reset before the request effect runs so new filters never use the old page.
  if (previousFilterKey !== filterKey) {
    setPreviousFilterKey(filterKey);
    setPagination(previous => ({ ...previous, currentPage: 0 }));
  }

  useEffect(() => {
    let cancelled = false;
    async function fetchProducts() {
      try {
        setLoading(true);
        setError(null);
        const params = {
          page: pagination.currentPage,
          size: pagination.pageSize,
          sortBy: sortBy,
          sortOrder: sortOrder,
        };

        const selectedCategoryIds = JSON.parse(categoryKey);
        if (selectedCategoryIds.length > 0) {
          params.categoryIds = selectedCategoryIds;
        }

        if (brandId) {
          params.brandId = brandId;
        }

        if (searchQuery.trim()) {
          params.search = searchQuery.trim();
        }

        if (vendorId) {
          params.vendorId = vendorId;
        }

        const response = await productService.getAll(params);
        if (cancelled) return;
        if (!response.ok || !Array.isArray(response.data?.data) || !response.data.pagination) {
          throw new Error('Cannot load products');
        }
        setProducts(response.data.data);
        setPagination(response.data.pagination);
      } catch {
        if (!cancelled) setError('Cannot load products');
      } finally {
        if (!cancelled) setLoading(false);
      }
    }

    fetchProducts();
    return () => { cancelled = true; };
  }, [categoryKey, brandId, vendorId, searchQuery, sortBy, sortOrder, pagination.currentPage, pagination.pageSize]);

  const handlePageChange = (newPage) => {
    setPagination(prev => ({ ...prev, currentPage: newPage }));
  };

  const handleSort = (field) => {
    if (sortBy === field) {
      setSortOrder(prev => prev === 'asc' ? 'desc' : 'asc');
    } else {
      setSortBy(field);
      setSortOrder('asc');
    }
    setPagination(prev => ({ ...prev, currentPage: 0 }));
  };

  const handleOpenVariantPopup = (product) => {
    setSelectedProduct(product);
  };

  const handleCloseVariantPopup = () => {
    setSelectedProduct(null);
  };

  if (loading) {
    return (
      <div className="product-list-container">
        <div className="product-list-loading-container">
          <div className="product-list-spinner"></div>
          <p>Loading products...</p>
        </div>
      </div>
    );
  }

  if (error) {
    return (
      <div className="product-list-container">
        <div className="product-list-error-state">
          <p>{error}</p>
        </div>
      </div>
    );
  }

  return (
    <div className="product-list-container user-view">
      <div className="list-header">
        <h2>Products</h2>
        {pagination.totalElements > 0 && (
          <span className="pagination-info">
            Page {pagination.currentPage + 1} of {pagination.totalPages} ({pagination.totalElements} total)
          </span>
        )}
      </div>

      <div className="sort-bar">
        <span className="sort-label">Sort by:</span>
        <button
          className={`sort-btn ${sortBy === 'name' ? 'active' : ''}`}
          onClick={() => handleSort('name')}
        >
          Name {sortBy === 'name' ? (sortOrder === 'asc' ? '↑' : '↓') : ''}
        </button>
        <button
          className={`sort-btn ${sortBy === 'variants.price' ? 'active' : ''}`}
          onClick={() => handleSort('variants.price')}
        >
          Price {sortBy === 'variants.price' ? (sortOrder === 'asc' ? '↑' : '↓') : ''}
        </button>
        <button
          className={`sort-btn ${sortBy === 'updatedAt' ? 'active' : ''}`}
          onClick={() => handleSort('updatedAt')}
        >
          Newest {sortBy === 'updatedAt' ? (sortOrder === 'asc' ? '↑' : '↓') : ''}
        </button>
      </div>
      
      {products.length === 0 ? (
        <div className="empty-state">
          <div className="empty-icon">📦</div>
          <h3>No products available</h3>
          <p>Please check back later</p>
        </div>
      ) : (
        <>
          <div className="product-grid">
            {products.map(product => (
              <ProductCard 
                key={product.id} 
                product={product} 
                onOpenVariantPopup={handleOpenVariantPopup}
              />
            ))}
          </div>
          
          {pagination.totalPages > 1 && (
            <div className="pagination-controls">
              <button
                className="pagination-btn"
                disabled={!pagination.hasPrevious}
                onClick={() => handlePageChange(pagination.currentPage - 1)}
              >
                Previous
              </button>
              
              <div className="pagination-numbers">
                {Array.from({ length: pagination.totalPages }, (_, i) => (
                  <button
                    key={i}
                    className={`pagination-number ${pagination.currentPage === i ? 'active' : ''}`}
                    onClick={() => handlePageChange(i)}
                  >
                    {i + 1}
                  </button>
                ))}
              </div>
              
              <button
                className="pagination-btn"
                disabled={!pagination.hasNext}
                onClick={() => handlePageChange(pagination.currentPage + 1)}
              >
                Next
              </button>
            </div>
          )}
        </>
      )}

      {selectedProduct && (
        <ProductVariantPopup 
          product={selectedProduct} 
          onClose={handleCloseVariantPopup}
        />
      )}
    </div>
  );
}

export default ProductList;
