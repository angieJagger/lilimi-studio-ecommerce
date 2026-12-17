import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { beforeEach, describe, expect, it } from 'vitest';
import { getTranslocoTestingModule } from '../../../testing/transloco-testing';
import { HomeHero } from './home-hero';

describe('HomeHero', () => {
  let fixture: ComponentFixture<HomeHero>;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [HomeHero, getTranslocoTestingModule()],
      providers: [provideRouter([])],
    }).compileComponents();

    fixture = TestBed.createComponent(HomeHero);
    fixture.detectChanges();
    await fixture.whenStable();
  });

  it('should create the component', () => {
    expect(fixture.componentInstance).toBeTruthy();
  });

  it('should show the animated film instead of a video', () => {
    const media: HTMLElement = fixture.nativeElement.querySelector('.hero__video');

    expect(media.querySelector('app-hero-animation')).not.toBeNull();
    expect(media.querySelector('video')).toBeNull();
  });

  it('should link the actions to the project inquiry and the services', () => {
    const links: HTMLAnchorElement[] = Array.from(
      fixture.nativeElement.querySelectorAll('.hero__actions a'),
    );

    expect(links.map((link) => link.getAttribute('href'))).toEqual([
      '/pl/project-inquiry',
      '/pl/services',
    ]);
  });
});
