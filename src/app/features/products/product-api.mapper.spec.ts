import { describe, expect, it } from 'vitest';
import { mapApiProductToProduct } from './product-api.mapper';
import type { ProductApiResponse } from './product-api.model';

describe('mapApiProductToProduct', () => {
  const product: ProductApiResponse = {
    id: 'pattern-001',
    slug: 'forest-dragon',
    productType: 'digital',
    name: {
      pl: 'Leśny smok',
      en: 'Forest dragon',
    },
    description: {
      pl: 'Cyfrowy wzór haftu.',
      en: 'Digital embroidery pattern.',
    },
    priceInGrosz: 2900,
    priceType: 'fixed',
    currency: 'PLN',
    fileFormats: ['PES', 'DST'],
    madeToOrder: false,
    personalizationAvailable: false,
  };

  it('should map a digital product to an embroidery pattern', () => {
    const result = mapApiProductToProduct(product);

    expect(result).toEqual({
      id: product.id,
      slug: product.slug,
      name: product.name,
      description: product.description,
      priceInGrosz: 2900,
      priceType: 'fixed',
      category: 'embroidery-patterns',
      fileFormats: ['PES', 'DST'],
      images: [],
      details: undefined,
    });
  });

  it('should exclude physical product properties from digital products', () => {
    const result = mapApiProductToProduct(product);

    expect(result).not.toHaveProperty('productType');
    expect(result).not.toHaveProperty('madeToOrder');
    expect(result).not.toHaveProperty('personalizationAvailable');
    expect(result).not.toHaveProperty('variantAttributes');
  });

  it('should map a physical product with custom variant attributes', () => {
    const variantAttributes = [
      { name: 'Color', values: ['Black', 'White'] },
      { name: 'Size', values: ['S', 'M', 'L'] },
    ];

    const result = mapApiProductToProduct({
      ...product,
      productType: 'physical',
      fileFormats: [],
      variantAttributes,
      madeToOrder: true,
      personalizationAvailable: true,
      priceInGrosz: 23900,
      priceType: 'from',
    });

    expect(result).toMatchObject({
      category: 'embroidered-products',
      productType: 'physical',
      variantAttributes,
      madeToOrder: true,
      personalizationAvailable: true,
      priceInGrosz: 23900,
      priceType: 'from',
    });

    expect(result).not.toHaveProperty('fileFormats');
  });

  it('should default missing physical variant attributes to an empty array', () => {
    const result = mapApiProductToProduct({
      ...product,
      productType: 'physical',
      fileFormats: [],
    });

    expect(result).toHaveProperty('variantAttributes', []);
  });

  it.each(['sweatshirt', 'tshirt', 'tote'] as const)(
    'should map a configurable %s product',
    (productType) => {
      const result = mapApiProductToProduct({
        ...product,
        productType,
        fileFormats: [],
        madeToOrder: true,
        personalizationAvailable: false,
      });

      expect(result).toMatchObject({
        category: 'embroidered-products',
        productType,
        madeToOrder: true,
        personalizationAvailable: false,
      });

      expect(result).not.toHaveProperty('variantAttributes');
      expect(result).not.toHaveProperty('fileFormats');
    },
  );

  it('should preserve product images', () => {
    const images = [
      {
        id: 'image-001',
        width: 1200,
        height: 900,
        primaryImage: true,
        alt: {
          pl: 'Leśny smok',
          en: 'Forest dragon',
        },
        version: 1,
      },
    ];

    const result = mapApiProductToProduct({
      ...product,
      images,
    });

    expect(result.images).toEqual(images);
  });

  it('should preserve localized product details', () => {
    const details = {
      entries: [
        {
          key: 'license',
          pl: 'Licencja komercyjna',
          en: 'Commercial licence',
        },
      ],
    };

    const result = mapApiProductToProduct({
      ...product,
      details,
    });

    expect(result.details).toEqual(details);
  });

  it('should preserve null product details', () => {
    const result = mapApiProductToProduct({
      ...product,
      details: null,
    });

    expect(result.details).toBeNull();
  });
});
