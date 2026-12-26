import { describe, expect, it } from 'vitest';
import { en } from './en';
import enAccount from './en/account.json';
import enAdmin from './en/admin.json';
import enCommon from './en/common.json';
import enPages from './en/pages.json';
import enShop from './en/shop.json';
import { pl } from './pl';
import plAccount from './pl/account.json';
import plAdmin from './pl/admin.json';
import plCommon from './pl/common.json';
import plPages from './pl/pages.json';
import plShop from './pl/shop.json';

function translationKeys(value: object, prefix = ''): string[] {
  return Object.entries(value).flatMap(([key, child]) =>
    typeof child === 'object' && child !== null
      ? translationKeys(child, `${prefix}${key}.`)
      : [`${prefix}${key}`],
  );
}

describe('translations', () => {
  it('should define the same keys in Polish and English', () => {
    expect(translationKeys(pl).sort()).toEqual(translationKeys(en).sort());
  });

  // Spreading the files would silently overwrite a section defined twice.
  it.each([
    ['pl', [plAccount, plAdmin, plCommon, plPages, plShop]],
    ['en', [enAccount, enAdmin, enCommon, enPages, enShop]],
  ])('should define each %s section in one file only', (_, files) => {
    const sections = files.flatMap((file) => Object.keys(file));

    expect(new Set(sections).size).toBe(sections.length);
  });
});
