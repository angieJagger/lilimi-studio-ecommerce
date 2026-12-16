import {
  afterNextRender,
  Component,
  DestroyRef,
  ElementRef,
  inject,
  signal,
  viewChild,
} from '@angular/core';
import { RouterLink } from '@angular/router';
import { TranslocoPipe, TranslocoService } from '@jsverse/transloco';

@Component({
  imports: [TranslocoPipe, RouterLink],
  selector: 'app-home-hero',
  styleUrl: './home-hero.scss',
  templateUrl: './home-hero.html',
})
export class HomeHero {
  /** How long the closing frame stays on screen before the film replays. */
  private static readonly replayDelayMs = 6000;

  /** Length of the fade-out, synchronized with the CSS transition. */
  private static readonly fadeMs = 450;

  protected readonly transloco = inject(TranslocoService);
  protected readonly restarting = signal(false);

  private readonly heroVideo = viewChild<ElementRef<HTMLVideoElement>>('heroVideo');
  private replayTimer: ReturnType<typeof setTimeout> | undefined;

  constructor() {
    inject(DestroyRef).onDestroy(() => clearTimeout(this.replayTimer));

    afterNextRender(() => {
      const video = this.heroVideo()?.nativeElement;

      if (!video) {
        return;
      }

      if (window.matchMedia?.('(prefers-reduced-motion: reduce)').matches) {
        const showLastFrame = () => {
          video.currentTime = video.duration;
        };

        if (video.readyState >= 1) {
          showLastFrame();
        } else {
          video.addEventListener('loadedmetadata', showLastFrame, { once: true });
        }

        return;
      }

      this.play(video);
    });
  }

  protected scheduleReplay(): void {
    clearTimeout(this.replayTimer);

    this.replayTimer = setTimeout(() => {
      this.restarting.set(true);

      this.replayTimer = setTimeout(() => {
        const video = this.heroVideo()?.nativeElement;

        if (video) {
          video.currentTime = 0;
          this.play(video);
        }

        this.restarting.set(false);
      }, HomeHero.fadeMs);
    }, HomeHero.replayDelayMs);
  }

  private play(video: HTMLVideoElement): void {
    if (typeof video.play === 'function') {
      void Promise.resolve(video.play()).catch(() => undefined);
    }
  }
}
