const FILE_EXTENSION_PATTERN = /\.[a-z0-9]+$/i;

const HTML_FILE_PATTERN = /\.html?$/i;

/**
 * Tells whether a request path points to a file, e.g. /images/logo.png or /favicon.ico.
 * Files that express.static could not find get a plain 404 instead of a rendered page.
 */
export function isStaticAssetPath(path: string): boolean {
  const lastSegment = path.slice(path.lastIndexOf('/') + 1);

  return FILE_EXTENSION_PATTERN.test(lastSegment);
}

export function isHtmlFilePath(path: string): boolean {
  try {
    return HTML_FILE_PATTERN.test(decodeURIComponent(path));
  } catch {
    return false;
  }
}
