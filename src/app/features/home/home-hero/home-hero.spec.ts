import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { getTranslocoTestingModule } from '../../../testing/transloco-testing';
import { HomeHero } from './home-hero';

describe('HomeHero', () => {
  let fixture: ComponentFixture<HomeHero>;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [HomeHero, getTranslocoTestingModule()],
      providers: [provideRouter([])],
    }).compileComponents();

    vi.stubGlobal('matchMedia', vi.fn().mockReturnValue({
      matches: false,
    }));

    vi.spyOn(HTMLMediaElement.prototype, 'play')
      .mockResolvedValue(undefined);
  });

  afterEach(() => {
    vi.useRealTimers();
    vi.restoreAllMocks();
    vi.unstubAllGlobals();
  });

  async function renderHero(): Promise<HTMLVideoElement> {
    fixture = TestBed.createComponent(HomeHero);
    fixture.detectChanges();
    await fixture.whenStable();

    return fixture.nativeElement.querySelector('video');
  }

  it('should create the component', async () => {
    await renderHero();

    expect(fixture.componentInstance).toBeTruthy();
  });

  it('should start video playback after rendering', async () => {
    const video = await renderHero();

    expect(video.play).toHaveBeenCalledTimes(1);
  });

  it('should show the closing frame when reduced motion is preferred', async () => {
    vi.stubGlobal('matchMedia', vi.fn().mockReturnValue({
      matches: true,
    }));

    const video = await renderHero();

    Object.defineProperty(video, 'duration', {
      configurable: true,
      value: 10,
    });

    video.dispatchEvent(new Event('loadedmetadata'));

    expect(video.play).not.toHaveBeenCalled();
    expect(video.currentTime).toBe(10);
  });

  it('should fade out and replay the video after the closing frame delay', async () => {
    const video = await renderHero();

    vi.useFakeTimers();

    video.currentTime = 10;
    video.dispatchEvent(new Event('ended'));

    vi.advanceTimersByTime(6000);
    fixture.detectChanges();

    expect(video.classList.contains('hero__video-media--hidden')).toBe(true);
    expect(video.play).toHaveBeenCalledTimes(1);

    vi.advanceTimersByTime(450);
    fixture.detectChanges();

    expect(video.currentTime).toBe(0);
    expect(video.play).toHaveBeenCalledTimes(2);
    expect(video.classList.contains('hero__video-media--hidden')).toBe(false);
  });

  it('should cancel pending replay when destroyed', async () => {
    const video = await renderHero();

    vi.useFakeTimers();

    video.dispatchEvent(new Event('ended'));
    fixture.destroy();

    vi.advanceTimersByTime(6450);

    expect(video.play).toHaveBeenCalledTimes(1);
  });
});
