import { provideRouter } from '@angular/router';
import { getTranslocoTestingModule } from '../../testing/transloco-testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ShopLayout } from './shop-layout';
import { signal } from '@angular/core';
import { ShopModeService } from '../../core/shop/shop-mode.service';

describe('ShopLayout', () => {
  let component: ShopLayout;
  let fixture: ComponentFixture<ShopLayout>;
  const demo = signal(true);

  beforeEach(async () => {
    demo.set(true);
    await TestBed.configureTestingModule({
      imports: [ShopLayout, getTranslocoTestingModule()],
      providers: [
        provideRouter([]),
        { provide: ShopModeService, useValue: { demo } },
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(ShopLayout);
    component = fixture.componentInstance;
    await fixture.whenStable();
  });

  it('should display one notice and remove it when demo mode is disabled', () => {
    expect(fixture.nativeElement.querySelectorAll('.shop-demo-notice')).toHaveLength(1);
    expect(fixture.nativeElement.querySelector('.shop-demo-notice').textContent)
      .toContain('Zamówienia służą wyłącznie testom');

    demo.set(false);
    fixture.detectChanges();

    expect(fixture.nativeElement.querySelector('.shop-demo-notice')).toBeNull();
  });

  it('should create', () => {
    expect(component).toBeTruthy();
  });
});
