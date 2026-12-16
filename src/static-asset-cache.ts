const HASHED_BUNDLE_PATTERN =
  /^(?:main|chunk|styles|polyfills|runtime)-[a-zA-Z0-9_-]{8}\.(?:js|css)$/;

const MEDIA_EXTENSIONS = new Set([
  '.png',
  '.jpg',
  '.jpeg',
  '.webp',
  '.avif',
  '.svg',
  '.gif',
  '.ico',
  '.mp4',
  '.webm',
]);

const ONE_YEAR_SECONDS = 365 * 24 * 60 * 60;
const ONE_HOUR_SECONDS = 60 * 60;

export function getStaticAssetCacheControl(fileName: string): string {
  if (HASHED_BUNDLE_PATTERN.test(fileName)) {
    return `public, max-age=${ONE_YEAR_SECONDS}, immutable`;
  }

  const extension = fileName.slice(fileName.lastIndexOf('.')).toLowerCase();

  if (MEDIA_EXTENSIONS.has(extension)) {
    return `public, max-age=${ONE_HOUR_SECONDS}`;
  }

  return 'no-cache';
}
