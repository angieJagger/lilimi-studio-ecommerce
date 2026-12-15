import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ProductCard } from './product-card';

describe('ProductCard', () => {
  let component: ProductCard;
  let fixture: ComponentFixture<ProductCard>;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [ProductCard],
    }).compileComponents();

    fixture = TestBed.createComponent(ProductCard);

    fixture.componentRef.setInput('productName', 'Wzór haftu „Leśny smok”');
    fixture.componentRef.setInput('typeLabel', 'Plik cyfrowy');
    fixture.componentRef.setInput('priceInGrosz', 2900);

    component = fixture.componentInstance;
    await fixture.whenStable();
  });

  it('should create', () => {
    expect(component).toBeTruthy();
  });

  it('should show file format chips instead of the description for digital products', async () => {
    fixture.componentRef.setInput('description', 'Plik cyfrowy w formatach DST, PES i JEF.');
    fixture.componentRef.setInput('digital', true);
    fixture.componentRef.setInput('fileFormats', ['DST', 'PES', 'JEF']);
    await fixture.whenStable();
    const element: HTMLElement = fixture.nativeElement;
    const chips = Array.from(element.querySelectorAll('.product-card__format'), (chip) =>
      chip.textContent?.trim(),
    );
    expect(chips).toEqual(['DST', 'PES', 'JEF']);
    expect(element.querySelector('.product-card__description')).toBeNull();
    expect(element.querySelector('.product-card__type-icon')).not.toBeNull();
  });

  it('should keep the description and hide the download icon for physical products', async () => {
    fixture.componentRef.setInput('description', 'Bluza z wybranym haftem.');
    await fixture.whenStable();
    const element: HTMLElement = fixture.nativeElement;
    expect(element.querySelector('.product-card__description')?.textContent).toContain('Bluza');
    expect(element.querySelector('.product-card__formats')).toBeNull();
    expect(element.querySelector('.product-card__type-icon')).toBeNull();
  });

  it('should show only the primary image on the card', async () => {
    const photo = {
      id: 'secondary',
      width: 400,
      height: 300,
      primaryImage: false,
      alt: { pl: 'Drugie', en: 'Second' },
      version: 2,
    };
    fixture.componentRef.setInput('slug', 'forest-dragon');
    fixture.componentRef.setInput('images', [
      photo,
      { ...photo, id: 'primary', primaryImage: true },
    ]);
    await fixture.whenStable();
    const images = fixture.nativeElement.querySelectorAll('img');
    expect(images).toHaveLength(1);
    expect(images[0].getAttribute('src')).toContain('/forest-dragon/images/primary/');
  });
});
