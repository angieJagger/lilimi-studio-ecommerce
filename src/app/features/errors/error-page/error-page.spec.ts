import { RESPONSE_INIT } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Meta } from '@angular/platform-browser';
import { ActivatedRoute, provideRouter } from '@angular/router';
import { getTranslocoTestingModule } from '../../../testing/transloco-testing';
import { ErrorPage, ErrorPageCode } from './error-page';

describe('ErrorPage', () => {
  let fixture: ComponentFixture<ErrorPage>;
  let responseInit: ResponseInit;

  async function render(errorCode: ErrorPageCode): Promise<HTMLElement> {
    responseInit = {};

    await TestBed.configureTestingModule({
      imports: [ErrorPage, getTranslocoTestingModule()],
      providers: [
        provideRouter([]),
        { provide: RESPONSE_INIT, useValue: responseInit },
        { provide: ActivatedRoute, useValue: { snapshot: { data: { errorCode } } } },
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(ErrorPage);
    await fixture.whenStable();

    return fixture.nativeElement as HTMLElement;
  }

  function linkTargets(element: HTMLElement): (string | null)[] {
    return Array.from(element.querySelectorAll('.error-page__actions a')).map((link) =>
      link.getAttribute('href'),
    );
  }

  it('should show the 404 message with localized links', async () => {
    const element = await render(404);

    expect(element.querySelector('.error-page__code')?.textContent).toContain('404');
    expect(element.querySelector('.error-page__label')?.textContent).toContain(
      'Błąd 404 · Nie znaleziono',
    );
    expect(element.querySelector('h1')?.textContent).toContain('Nie znaleźliśmy tej strony.');
    expect(linkTargets(element)).toEqual(['/pl', '/pl/services']);
  });

  it('should show the 403 message with a sign-in link', async () => {
    const element = await render(403);

    expect(element.querySelector('.error-page__code')?.textContent).toContain('403');
    expect(element.querySelector('h1')?.textContent).toContain('Ta strona wymaga dostępu.');
    expect(linkTargets(element)).toEqual(['/pl/account/login', '/pl']);
    expect(responseInit.status).toBe(403);
  });

  it('should set the 404 status of the server response', async () => {
    await render(404);

    expect(responseInit.status).toBe(404);
  });

  it('should mark the page as noindex until it is left', async () => {
    await render(404);
    const meta = TestBed.inject(Meta);

    expect(meta.getTag("name='robots'")?.content).toBe('noindex');

    fixture.destroy();

    expect(meta.getTag("name='robots'")).toBeNull();
  });

  it('should offer a retry and a contact link on the 503 page', async () => {
    const element = await render(503);
    const retry = element.querySelector<HTMLButtonElement>('.error-page__actions button');

    expect(element.querySelector('h1')?.textContent).toContain('Strona jest chwilowo niedostępna.');
    expect(retry?.textContent).toContain('Spróbuj ponownie');
    expect(linkTargets(element)).toEqual(['/pl/contact']);
    expect(responseInit.status).toBe(503);
  });
});
