import { describe, expect, it } from 'vitest';
import { getStaticAssetCacheControl } from './static-asset-cache';

describe('getStaticAssetCacheControl', () => {
  it.each([
    'main-KN2TD5GY.js',
    'styles-ZJIKYXCC.css',
    'chunk-ZNHbafBV.js',
    'chunk--qVtRWfv.js',
  ])('should cache hashed bundles for one year: %s', fileName => {
    expect(getStaticAssetCacheControl(fileName))
      .toBe('public, max-age=31536000, immutable');
  });

  it.each([
    'logo.png',
    'product.jpg',
    'product.jpeg',
    'banner.webp',
    'background.avif',
    'icon.svg',
    'animation.gif',
    'favicon.ico',
    'lilimi-hero.mp4',
    'lilimi-hero.webm',
    'PHOTO.JPG',
  ])('should cache media files for one hour: %s', fileName => {
    expect(getStaticAssetCacheControl(fileName))
      .toBe('public, max-age=3600');
  });

  it.each([
    'index.html',
    'index.csr.html',
    'robots.txt',
    'sitemap.xml',
    'config.json',
    'main.js',
    'styles.css',
    'README',
    'custom-calendar.js',
  ])('should require revalidation for unversioned files: %s', fileName => {
    expect(getStaticAssetCacheControl(fileName))
      .toBe('no-cache');
  });
});
