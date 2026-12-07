import { useEffect, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { brandService } from '../../services/brandService';
import { productService } from '../../services/productService';
import ProductVariantPopup from '../../components/product/popup/ProductVariantPopup';
import { useProductVariantPopup } from '../../components/product/popup/useProductVariantPopup';
import defaultProductImage from '../../assets/product.png';
import './BrandDetailPage.css';

const PAGE_SIZE = 12;
const SORT_OPTIONS = {
  newest: { label: 'Newest arrivals', sortBy: 'updatedAt', sortOrder: 'desc' },
  'name-asc': { label: 'Name: A to Z', sortBy: 'name', sortOrder: 'asc' },
  'name-desc': { label: 'Name: Z to A', sortBy: 'name', sortOrder: 'desc' },
  'price-asc': {
    label: 'Price: low to high',
    sortBy: 'variants.price',
    sortOrder: 'asc',
  },
  'price-desc': {
    label: 'Price: high to low',
    sortBy: 'variants.price',
    sortOrder: 'desc',
  },
};
const formatPrice = new Intl.NumberFormat('en-US', {
  style: 'currency',
  currency: 'USD',
});
const ICONS = {
  arrow: 'M5 12h14m-6-6 6 6-6 6',
  back: 'M19 12H5m6 6-6-6 6-6',
  chevron: 'm9 5 7 7-7 7',
  search: 'm21 21-4.4-4.4M19 10.5a8.5 8.5 0 1 1-17 0 8.5 8.5 0 0 1 17 0Z',
  bag: 'M6 7h12l2 14H4L6 7Zm3 0V5a3 3 0 0 1 6 0v2',
  box: 'm12 3 9 5-9 5-9-5 9-5Zm-9 5v9l9 5 9-5V8m-9 5v9M7.5 5.5l9 5',
  close: 'm6 6 12 12M6 18 18 6',
  retry: 'M20 7v5h-5m4.2-5a8 8 0 1 0 .3 9M20 12a8 8 0 0 0-.8-5',
};

function BrandDetailsIcon({ name }) {
  return (
    <svg
      className="brand-details-icon"
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth="1.7"
      strokeLinecap="round"
      strokeLinejoin="round"
      aria-hidden="true"
    >
      <path d={ICONS[name]} />
    </svg>
  );
}

function BrandDetailsProductCard({ product, onChoose, loadingOptions }) {
  const variants = product.variants || [];
  const image = variants
    .flatMap((variant) => variant.images || [])
    .find(Boolean);
  const imageUrl =
    (typeof image === 'string' ? image : image?.url) || defaultProductImage;
  const prices = variants
    .filter((v) => v.price != null && Number.isFinite(Number(v.price)))
    .map((v) => Number(v.price));
  const minPrice = prices.length ? Math.min(...prices) : null;
  const hasRange = prices.length > 1 && minPrice !== Math.max(...prices);
  const inStock =
    !['ARCHIVED', 'OUT_OF_STOCK'].includes(product.status) &&
    variants.some((v) => Number(v.stock) > 0);
  return (
    <article className="brand-details-card">
      <Link
        className="brand-details-card-media"
        to={`/product/${product.id}`}
        tabIndex={-1}
        aria-hidden="true"
      >
        <img
          className="brand-details-card-image"
          src={imageUrl}
          alt=""
          loading="lazy"
          onError={(event) => {
            event.currentTarget.onerror = null;
            event.currentTarget.src = defaultProductImage;
          }}
        />
        {variants.length > 1 && (
          <span className="brand-details-card-options">
            {variants.length} options
          </span>
        )}
        <span className="brand-details-card-preview">
          <BrandDetailsIcon name="arrow" />
        </span>
      </Link>
      <div className="brand-details-card-content">
        <p className="brand-details-card-brand">
          {product.brand?.name || 'Collection'}
        </p>
        <h3 className="brand-details-card-title">
          <Link
            className="brand-details-card-link"
            to={`/product/${product.id}`}
          >
            {product.name}
          </Link>
        </h3>
        <p
          className={`brand-details-card-stock ${inStock ? 'brand-details-card-stock--available' : ''}`}
        >
          <span className="brand-details-stock-dot" />
          {inStock ? 'In stock' : 'Out of stock'}
        </p>
        <div className="brand-details-card-bottom">
          <div className="brand-details-card-pricing">
            <span className="brand-details-card-price-label">
              {hasRange ? 'From' : 'Price'}
            </span>
            <span className="brand-details-card-price">
              {minPrice == null ? 'View details' : formatPrice.format(minPrice)}
            </span>
          </div>
          <button
            className="brand-details-card-action"
            type="button"
            onClick={() => onChoose(product)}
            disabled={!inStock || loadingOptions}
            aria-busy={loadingOptions}
            aria-label={`Choose options for ${product.name}`}
          >
            {loadingOptions ? <i className="fas fa-spinner fa-spin" /> : <BrandDetailsIcon name="bag" />}
          </button>
        </div>
      </div>
    </article>
  );
}

function BrandDetailsSkeleton({ hero = false }) {
  if (hero)
    return (
      <div
        className="brand-details-hero-skeleton"
        role="status"
        aria-label="Loading brand"
      >
        <div className="brand-details-skeleton brand-details-skeleton-heading" />
        <div className="brand-details-skeleton brand-details-skeleton-text" />
        <div className="brand-details-skeleton brand-details-skeleton-text brand-details-skeleton-text--short" />
        <span className="brand-details-sr-only">Loading brand details…</span>
      </div>
    );
  return (
    <div
      className="brand-details-grid"
      role="status"
      aria-label="Loading products"
    >
      {Array.from({ length: 8 }, (_, index) => (
        <div
          className="brand-details-card brand-details-card--skeleton"
          key={index}
          aria-hidden="true"
        >
          <div className="brand-details-skeleton brand-details-skeleton-image" />
          <div className="brand-details-card-content">
            <div className="brand-details-skeleton brand-details-skeleton-text" />
            <div className="brand-details-skeleton brand-details-skeleton-text brand-details-skeleton-text--short" />
          </div>
        </div>
      ))}
      <span className="brand-details-sr-only">Loading the collection…</span>
    </div>
  );
}

function getPageItems(current, total) {
  const pages =
    total <= 7
      ? Array.from({ length: total }, (_, i) => i)
      : [...new Set([0, current - 1, current, current + 1, total - 1])]
          .filter((p) => p >= 0 && p < total)
          .sort((a, b) => a - b);
  return pages.flatMap((page, index) =>
    index && page - pages[index - 1] > 1 ? [`gap-${page}`, page] : [page],
  );
}

function BrandDetailsContent({ brandId }) {
  const [brandState, setBrandState] = useState({
    data: null,
    loading: true,
    error: null,
  });
  const [productState, setProductState] = useState({
    data: [],
    pagination: null,
    loading: true,
    error: null,
  });
  const [catalogTotal, setCatalogTotal] = useState(null);
  const [draftSearch, setDraftSearch] = useState('');
  const [query, setQuery] = useState({ page: 0, search: '', sort: 'newest' });
  const [reloadVersion, setReloadVersion] = useState(0);
  const popup = useProductVariantPopup();
  const [failedLogo, setFailedLogo] = useState(null);
  const { page, search, sort } = query;

  useEffect(() => {
    let cancelled = false;
    async function loadBrand() {
      setBrandState((current) => ({ ...current, loading: true, error: null }));
      try {
        const response = await brandService.getById(brandId);
        if (!response.ok || !response.data?.data)
          throw new Error(
            response.status === 404
              ? 'This brand could not be found.'
              : 'We couldn’t load this brand. Please try again.',
          );
        if (!cancelled)
          setBrandState({
            data: response.data.data,
            loading: false,
            error: null,
          });
      } catch (error) {
        if (!cancelled)
          setBrandState({
            data: null,
            loading: false,
            error: error.message || 'We couldn’t load this brand.',
          });
      }
    }
    loadBrand();
    return () => {
      cancelled = true;
    };
  }, [brandId, reloadVersion]);

  useEffect(() => {
    let cancelled = false;
    async function loadProducts() {
      setProductState((current) => ({
        ...current,
        loading: true,
        error: null,
      }));
      try {
        const { sortBy, sortOrder } = SORT_OPTIONS[sort];
        const response = await productService.getAll({
          brandId,
          page,
          size: PAGE_SIZE,
          sortBy,
          sortOrder,
          ...(search ? { search } : {}),
        });
        if (!response.ok || !Array.isArray(response.data?.data))
          throw new Error('We couldn’t load the collection. Please try again.');
        if (cancelled) return;
        const pagination = response.data.pagination || {
          currentPage: page,
          pageSize: PAGE_SIZE,
          totalElements: response.data.data.length,
          totalPages: 1,
        };
        setProductState({
          data: response.data.data,
          pagination,
          loading: false,
          error: null,
        });
        if (!search) setCatalogTotal(pagination.totalElements);
      } catch (error) {
        if (!cancelled)
          setProductState((current) => ({
            ...current,
            loading: false,
            error: error.message || 'We couldn’t load the collection.',
          }));
      }
    }
    loadProducts();
    return () => {
      cancelled = true;
    };
  }, [brandId, page, search, sort, reloadVersion]);

  const brand = brandState.data;
  const {
    data: products,
    pagination,
    loading: productsLoading,
    error: productsError,
  } = productState;
  const total = pagination?.totalElements ?? 0;
  const totalPages = pagination?.totalPages ?? 0;
  const clearSearch = () => {
    setDraftSearch('');
    setQuery((current) => ({ ...current, search: '', page: 0 }));
  };
  const retry = () => setReloadVersion((current) => current + 1);
  const changePage = (newPage) => {
    setQuery((current) => ({ ...current, page: newPage }));
    document.getElementById('brand-details-catalog')?.scrollIntoView({
      behavior: window.matchMedia('(prefers-reduced-motion: reduce)').matches
        ? 'instant'
        : 'smooth',
      block: 'start',
    });
  };

  return (
    <>
      <div className="brand-details-page">
        <nav className="brand-details-breadcrumbs" aria-label="Breadcrumb">
          <Link className="brand-details-breadcrumb-link" to="/home">
            Marketplace
          </Link>
          <BrandDetailsIcon name="chevron" />
          <span
            className="brand-details-breadcrumb-current"
            aria-current="page"
          >
            {brand?.name || 'Brand collection'}
          </span>
        </nav>
        {brandState.loading && !brand ? (
          <BrandDetailsSkeleton hero />
        ) : brandState.error || !brand ? (
          <section
            className="brand-details-state brand-details-state--page"
            role="alert"
          >
            <span className="brand-details-state-icon">
              <BrandDetailsIcon name="box" />
            </span>
            <p className="brand-details-eyebrow">BRAND COLLECTION</p>
            <h1 className="brand-details-state-title">
              This page is taking a detour.
            </h1>
            <p className="brand-details-state-description">
              {brandState.error || 'This brand could not be found.'}
            </p>
            <div className="brand-details-state-actions">
              <button
                className="brand-details-button brand-details-button--primary"
                type="button"
                onClick={retry}
              >
                <BrandDetailsIcon name="retry" />
                Try again
              </button>
              <Link
                className="brand-details-button brand-details-button--secondary"
                to="/home"
              >
                Back to marketplace
              </Link>
            </div>
          </section>
        ) : (
          <>
            <section
              className="brand-details-hero"
              aria-labelledby="brand-details-title"
            >
              <div className="brand-details-hero-copy">
                <p className="brand-details-hero-eyebrow">
                  <span className="brand-details-hero-line" />
                  THE BRAND EDIT
                </p>
                <h1 className="brand-details-title" id="brand-details-title">
                  {brand.name}
                  <span className="brand-details-title-dot">.</span>
                </h1>
                <p className="brand-details-description">
                  {brand.description ||
                    `Get to know ${brand.name}. Explore the collection and find something that fits your everyday.`}
                </p>
                <div className="brand-details-hero-footer">
                  <a
                    className="brand-details-hero-cta"
                    href="#brand-details-catalog"
                  >
                    Explore the collection
                    <BrandDetailsIcon name="arrow" />
                  </a>
                  <span className="brand-details-hero-count">
                    {catalogTotal == null
                      ? 'Discover the collection'
                      : `${catalogTotal} ${catalogTotal === 1 ? 'product' : 'products'} to explore`}
                  </span>
                </div>
              </div>
              <div className="brand-details-brand-mark">
                <div className="brand-details-logo-frame">
                  {brand.image && failedLogo !== brand.image ? (
                    <img
                      className="brand-details-logo"
                      src={brand.image}
                      alt={`${brand.name} logo`}
                      onError={() => setFailedLogo(brand.image)}
                    />
                  ) : (
                    <span className="brand-details-logo-fallback">
                      {brand.name?.slice(0, 2).toUpperCase()}
                    </span>
                  )}
                </div>
                <span className="brand-details-brand-caption">
                  A collection by {brand.name}
                </span>
              </div>
            </section>
            <section
              className="brand-details-catalog"
              id="brand-details-catalog"
              aria-labelledby="brand-details-catalog-title"
            >
              <div className="brand-details-section-heading">
                <div className="brand-details-section-copy">
                  <p className="brand-details-eyebrow">
                    FIND YOUR NEXT FAVORITE
                  </p>
                  <h2
                    className="brand-details-section-title"
                    id="brand-details-catalog-title"
                  >
                    The collection
                    <span className="brand-details-total">
                      {catalogTotal ?? '—'}
                    </span>
                  </h2>
                </div>
                <p className="brand-details-section-note">
                  Different choices. One brand you love.
                </p>
              </div>
              <div className="brand-details-toolbar">
                <form
                  className="brand-details-search"
                  role="search"
                  onSubmit={(event) => {
                    event.preventDefault();
                    setQuery((current) => ({
                      ...current,
                      search: draftSearch.trim(),
                      page: 0,
                    }));
                  }}
                >
                  <BrandDetailsIcon name="search" />
                  <label
                    className="brand-details-sr-only"
                    htmlFor="brand-details-search-input"
                  >
                    Search {brand.name} products
                  </label>
                  <input
                    className="brand-details-search-input"
                    id="brand-details-search-input"
                    type="search"
                    value={draftSearch}
                    onChange={(event) => setDraftSearch(event.target.value)}
                    placeholder={`Search in ${brand.name}…`}
                    maxLength={100}
                  />
                  {draftSearch && (
                    <button
                      className="brand-details-search-clear"
                      type="button"
                      onClick={clearSearch}
                      aria-label="Clear search"
                    >
                      <BrandDetailsIcon name="close" />
                    </button>
                  )}
                  <button className="brand-details-search-submit" type="submit">
                    Search
                  </button>
                </form>
                <div className="brand-details-sort">
                  <label
                    className="brand-details-sort-label"
                    htmlFor="brand-details-sort-select"
                  >
                    Sort by
                  </label>
                  <select
                    className="brand-details-sort-select"
                    id="brand-details-sort-select"
                    value={sort}
                    onChange={(event) =>
                      setQuery((current) => ({
                        ...current,
                        sort: event.target.value,
                        page: 0,
                      }))
                    }
                  >
                    {Object.entries(SORT_OPTIONS).map(([value, option]) => (
                      <option value={value} key={value}>
                        {option.label}
                      </option>
                    ))}
                  </select>
                </div>
              </div>
              <div className="brand-details-results-heading">
                <p className="brand-details-results-count" aria-live="polite">
                  {productsLoading
                    ? 'Finding your next favorite…'
                    : productsError
                      ? 'Collection unavailable'
                      : `${total} ${total === 1 ? 'product' : 'products'}${search ? ` matching “${search}”` : ` from ${brand.name}`}`}
                </p>
                {search && (
                  <button
                    className="brand-details-search-chip"
                    type="button"
                    onClick={clearSearch}
                  >
                    Clear search
                    <BrandDetailsIcon name="close" />
                  </button>
                )}
              </div>
              {productsLoading ? (
                <BrandDetailsSkeleton />
              ) : productsError ? (
                <div className="brand-details-state" role="alert">
                  <span className="brand-details-state-icon">
                    <BrandDetailsIcon name="retry" />
                  </span>
                  <h3 className="brand-details-state-title">
                    Let’s give that another try.
                  </h3>
                  <p className="brand-details-state-description">
                    {productsError}
                  </p>
                  <button
                    className="brand-details-button brand-details-button--primary"
                    type="button"
                    onClick={retry}
                  >
                    Reload collection
                  </button>
                </div>
              ) : products.length === 0 ? (
                <div className="brand-details-state">
                  <span className="brand-details-state-icon">
                    <BrandDetailsIcon name={search ? 'search' : 'box'} />
                  </span>
                  <h3 className="brand-details-state-title">
                    {search
                      ? 'Nothing here just yet.'
                      : 'Good things are on their way.'}
                  </h3>
                  <p className="brand-details-state-description">
                    {search
                      ? `We couldn’t find a match for “${search}”. Try another name or explore the full collection.`
                      : `${brand.name} hasn’t added any products yet. Check back soon for the collection.`}
                  </p>
                  {search ? (
                    <button
                      className="brand-details-button brand-details-button--primary"
                      type="button"
                      onClick={clearSearch}
                    >
                      View all products
                      <BrandDetailsIcon name="arrow" />
                    </button>
                  ) : (
                    <Link
                      className="brand-details-button brand-details-button--secondary"
                      to="/home"
                    >
                      Explore the marketplace
                      <BrandDetailsIcon name="arrow" />
                    </Link>
                  )}
                </div>
              ) : (
                <div className="brand-details-grid">
                  {products.map((product) => (
                    <BrandDetailsProductCard
                      key={product.id}
                      product={product}
                      onChoose={popup.open}
                      loadingOptions={popup.loadingId === product.id}
                    />
                  ))}
                </div>
              )}
              {!productsError && totalPages > 1 && (
                <nav
                  className="brand-details-pagination"
                  aria-label="Collection pagination"
                >
                  <span className="brand-details-pagination-summary">
                    Page {page + 1} of {totalPages}
                  </span>
                  <div className="brand-details-pagination-pages">
                    <button
                      className="brand-details-page-button brand-details-page-button--arrow"
                      type="button"
                      disabled={productsLoading || page === 0}
                      onClick={() => changePage(page - 1)}
                      aria-label="Previous page"
                    >
                      <BrandDetailsIcon name="back" />
                    </button>
                    {getPageItems(page, totalPages).map((item) =>
                      typeof item === 'string' ? (
                        <span
                          className="brand-details-pagination-gap"
                          key={item}
                        >
                          …
                        </span>
                      ) : (
                        <button
                          className={`brand-details-page-button ${page === item ? 'brand-details-page-button--current' : ''}`}
                          type="button"
                          key={item}
                          disabled={productsLoading}
                          onClick={() => changePage(item)}
                          aria-current={page === item ? 'page' : undefined}
                          aria-label={`Page ${item + 1}`}
                        >
                          {item + 1}
                        </button>
                      ),
                    )}
                    <button
                      className="brand-details-page-button brand-details-page-button--arrow"
                      type="button"
                      disabled={productsLoading || page >= totalPages - 1}
                      onClick={() => changePage(page + 1)}
                      aria-label="Next page"
                    >
                      <BrandDetailsIcon name="arrow" />
                    </button>
                  </div>
                  <Link className="brand-details-marketplace-link" to="/home">
                    More to discover
                    <BrandDetailsIcon name="arrow" />
                  </Link>
                </nav>
              )}
            </section>
            <div className="brand-details-back-footer">
              <Link className="brand-details-back-link" to="/home">
                <BrandDetailsIcon name="back" />
                Keep exploring the marketplace
              </Link>
            </div>
          </>
        )}
      </div>
      {popup.product && (
        <ProductVariantPopup
          product={popup.product}
          onClose={popup.close}
        />
      )}
    </>
  );
}

export default function BrandDetailPage() {
  const { id } = useParams();
  return <BrandDetailsContent key={id} brandId={id} />;
}
