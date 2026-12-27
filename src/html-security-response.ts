import { parse, type DefaultTreeAdapterTypes } from 'parse5';
import { createContentSecurityPolicy } from './content-security-policy';

const CSP_NONCE_PLACEHOLDER = '__CSP_NONCE__';

const NONCE_ELEMENTS = new Set(['script', 'style', 'link']);

type NonceReplacement = {
  start: number;
  end: number;
};

export async function secureHtmlResponse(response: Response): Promise<Response> {
  const contentType = response.headers.get('Content-Type');
  const mediaType = contentType?.split(';')[0].trim().toLowerCase();

  if (
    mediaType !== 'text/html' ||
    response.body === null ||
    response.status === 206 ||
    (response.status >= 300 && response.status < 400)
  ) {
    return response;
  }

  const { nonce, policy } = createContentSecurityPolicy();
  const html = await response.text();

  return new Response(applyCspNonce(html, nonce), {
    status: response.status,
    statusText: response.statusText,
    headers: createHtmlSecurityHeaders(response.headers, policy),
  });
}

export function createHtmlSecurityHeaders(originalHeaders: Headers, policy: string): Headers {
  const headers = new Headers(originalHeaders);

  headers.set('Content-Security-Policy', policy);
  headers.set('Cache-Control', 'no-store');

  headers.delete('Content-Length');
  headers.delete('ETag');
  headers.delete('Last-Modified');

  return headers;
}

export function applyCspNonce(html: string, nonce: string): string {
  const document = parse(html, {
    sourceCodeLocationInfo: true,
    scriptingEnabled: false,
  });

  const root = document.childNodes.find(
    (node): node is DefaultTreeAdapterTypes.Element => 'tagName' in node && node.tagName === 'html',
  );

  if (!root) {
    return html;
  }

  const replacements: NonceReplacement[] = [];

  for (const section of root.childNodes) {
    if (!('tagName' in section) || (section.tagName !== 'head' && section.tagName !== 'body')) {
      continue;
    }

    for (const element of getNonceCandidates(section)) {
      const replacement = getNonceReplacement(html, element);

      if (replacement) {
        replacements.push(replacement);
      }
    }
  }

  let result = html;

  for (const { start, end } of replacements.sort((a, b) => b.start - a.start)) {
    result = result.slice(0, start) + nonce + result.slice(end);
  }

  return result;
}

function getNonceAttributeName(tagName: string): string | undefined {
  if (tagName === 'app-root') {
    return 'ngcspnonce';
  }

  return NONCE_ELEMENTS.has(tagName) ? 'nonce' : undefined;
}

function* getNonceCandidates(
  section: DefaultTreeAdapterTypes.Element,
): Generator<DefaultTreeAdapterTypes.Element> {
  for (const child of section.childNodes) {
    if (!('tagName' in child)) {
      continue;
    }

    if (section.tagName === 'head' && child.tagName === 'noscript') {
      for (const fallback of child.childNodes) {
        if (
          'tagName' in fallback &&
          fallback.tagName === 'link' &&
          fallback.attrs.some(({ name, value }) => name === 'rel' && value === 'stylesheet')
        ) {
          yield fallback;
        }
      }

      continue;
    }

    yield child;
  }
}

function getNonceReplacement(
  html: string,
  element: DefaultTreeAdapterTypes.Element,
): NonceReplacement | undefined {
  const attributeName = getNonceAttributeName(element.tagName);

  if (!attributeName) {
    return undefined;
  }

  const hasNoncePlaceholder = element.attrs.some(
    (attr) => attr.name === attributeName && attr.value === CSP_NONCE_PLACEHOLDER,
  );

  const location = element.sourceCodeLocation?.attrs?.[attributeName];

  if (!hasNoncePlaceholder || !location) {
    return undefined;
  }

  const source = html.slice(location.startOffset, location.endOffset);
  const offset = source.indexOf(CSP_NONCE_PLACEHOLDER);

  if (offset === -1) {
    return undefined;
  }

  const start = location.startOffset + offset;

  return {
    start,
    end: start + CSP_NONCE_PLACEHOLDER.length,
  };
}
