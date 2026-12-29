import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Title } from '@angular/platform-browser';
import { provideRouter, TitleStrategy } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { AppTitleStrategy } from './app-title-strategy';

@Component({ template: '' })
class TestPage {}

describe('AppTitleStrategy', () => {
  let harness: RouterTestingHarness;
  let title: Title;

  beforeEach(async () => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([
          {
            path: 'missing',
            component: TestPage,
            title: () => 'Nie znaleziono strony | Lilimi Studio',
          },
          { path: 'about', component: TestPage },
        ]),
        { provide: TitleStrategy, useClass: AppTitleStrategy },
      ],
    });

    title = TestBed.inject(Title);
    harness = await RouterTestingHarness.create();
  });

  it('should use the title of the route', async () => {
    await harness.navigateByUrl('/missing');

    expect(title.getTitle()).toBe('Nie znaleziono strony | Lilimi Studio');
  });

  it('should go back to the default title on a page without its own title', async () => {
    await harness.navigateByUrl('/missing');
    await harness.navigateByUrl('/about');

    expect(title.getTitle()).toBe('Lilimi Studio');
  });
});
