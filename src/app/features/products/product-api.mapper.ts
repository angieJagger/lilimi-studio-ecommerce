import type { ProductApiResponse } from './product-api.model';
import type { Product } from './product.model';

export function mapApiProductToProduct(response: ProductApiResponse): Product {
  const common = {
    id: response.id,
    details: response.details,
    images: response.images ?? [],
    slug: response.slug,
    name: response.name,
    description: response.description,
    priceInGrosz: response.priceInGrosz,
    priceType: response.priceType,
  };

  if (response.productType === 'digital') {
    return {
      ...common,
      category: 'embroidery-patterns',
      fileFormats: response.fileFormats,
    };
  }

  return {
    ...common,
    category: 'embroidered-products',
    productType: response.productType,
    ...(response.productType === 'physical' ? { variantAttributes: response.variantAttributes ?? [] } : {}),
    madeToOrder: response.madeToOrder,
    personalizationAvailable: response.personalizationAvailable,
  };
}
