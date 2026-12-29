import { ComponentFixture, TestBed } from '@angular/core/testing';
import { About } from './about';
import { provideRouter } from '@angular/router';
import { getTranslocoTestingModule } from '../../testing/transloco-testing';

describe('About', () => {
  let component: About;
  let fixture: ComponentFixture<About>;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [About, getTranslocoTestingModule()],
      providers: [provideRouter([])],
    }).compileComponents();

    fixture = TestBed.createComponent(About);
    component = fixture.componentInstance;
    await fixture.whenStable();
  });

  it('should create', () => {
    expect(component).toBeTruthy();
  });

  it('should show the founder photo with highlights and the three project principles', () => {
    const element: HTMLElement = fixture.nativeElement;
    const photo = element.querySelector<HTMLImageElement>('.about__image');
    expect(photo?.getAttribute('src')).toBe('/images/about/lilimi-founder.webp');
    expect(photo?.getAttribute('alt')).toBeTruthy();
    const highlights = Array.from(element.querySelectorAll('.about__highlight'), (item) =>
      item.textContent?.trim(),
    );
    expect(highlights).toEqual(['Kod', 'Projektowanie', 'Design']);
    expect(element.querySelectorAll('.about__values li')).toHaveLength(3);
    expect(element.textContent).not.toContain('about.');
  });
});
