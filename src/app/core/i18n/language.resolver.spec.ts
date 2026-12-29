import { DOCUMENT } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { ActivatedRouteSnapshot, RouterStateSnapshot } from '@angular/router';
import { TranslocoService } from '@jsverse/transloco';
import { firstValueFrom, isObservable, of, throwError } from 'rxjs';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { languageResolver } from './language.resolver';

describe('languageResolver', () => {
  const transloco = {
    load: vi.fn(),
    setActiveLang: vi.fn(),
  };

  const mockDocument = {
    documentElement: { lang: '' },
  };

  beforeEach(() => {
    transloco.load.mockReset();
    transloco.setActiveLang.mockReset();
    mockDocument.documentElement.lang = '';

    TestBed.configureTestingModule({
      providers: [
        { provide: TranslocoService, useValue: transloco },
        { provide: DOCUMENT, useValue: mockDocument },
      ],
    });
  });

  async function resolveLanguage(language: string) {
    const route: Partial<ActivatedRouteSnapshot> = {
      data: { language },
    };

    const result = TestBed.runInInjectionContext(() =>
      languageResolver(route as ActivatedRouteSnapshot, {} as RouterStateSnapshot),
    );

    return isObservable(result) ? firstValueFrom(result) : result;
  }

  it.each(['pl', 'en'])('should load and activate the %s language', async (language) => {
    const translations = { title: 'Test' };
    transloco.load.mockReturnValue(of(translations));

    const result = await resolveLanguage(language);

    expect(result).toEqual(translations);
    expect(transloco.load).toHaveBeenCalledExactlyOnceWith(language);
    expect(transloco.setActiveLang).toHaveBeenCalledExactlyOnceWith(language);
    expect(mockDocument.documentElement.lang).toBe(language);
  });

  it('should reject unsupported languages', async () => {
    await expect(resolveLanguage('de')).rejects.toThrow('Unsupported route language: de');

    expect(transloco.load).not.toHaveBeenCalled();
    expect(transloco.setActiveLang).not.toHaveBeenCalled();
  });

  it('should preserve the current language when loading fails', async () => {
    mockDocument.documentElement.lang = 'pl';

    transloco.load.mockReturnValue(throwError(() => new Error('Translation loading failed')));

    await expect(resolveLanguage('en')).rejects.toThrow('Translation loading failed');

    expect(transloco.setActiveLang).not.toHaveBeenCalled();
    expect(mockDocument.documentElement.lang).toBe('pl');
  });
});
