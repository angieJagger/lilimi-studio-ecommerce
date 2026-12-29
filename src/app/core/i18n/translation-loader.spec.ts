import { firstValueFrom } from 'rxjs';
import { describe, expect, it } from 'vitest';
import { TranslationLoader } from './translation-loader';

describe('TranslationLoader', () => {
  const loader = new TranslationLoader();

  it('should load Polish translations', async () => {
    const translations = await firstValueFrom(loader.getTranslation('pl'));

    expect(translations).toHaveProperty('customerRegister.title', 'Utwórz konto');
  });

  it('should load English translations', async () => {
    const translations = await firstValueFrom(loader.getTranslation('en'));

    expect(translations).toHaveProperty('customerRegister.title', 'Create an account');
  });

  it('should reject unsupported languages', async () => {
    await expect(firstValueFrom(loader.getTranslation('de'))).rejects.toThrow(
      'Unsupported language: de',
    );
  });
});
