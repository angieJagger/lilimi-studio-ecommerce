import { afterNextRender, Component, DestroyRef, ElementRef, inject } from '@angular/core';
import { HeroFlightScene } from './scenes/hero-flight-scene';
import { HeroProductsScene } from './scenes/hero-products-scene';
import { HeroWordsScene } from './scenes/hero-words-scene';

/**
 * The homepage hero film, recreated in HTML/CSS instead of a video file. The server renders the
 * first frame; in the browser the player and the timeline are loaded lazily and start the loop.
 */
@Component({
  imports: [HeroFlightScene, HeroProductsScene, HeroWordsScene],
  selector: 'app-hero-animation',
  styleUrl: './hero-animation.scss',
  templateUrl: './hero-animation.html',
})
export class HeroAnimation {
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);

  constructor() {
    let destroyed = false;
    let stop: (() => void) | undefined;

    inject(DestroyRef).onDestroy(() => {
      destroyed = true;
      stop?.();
    });

    afterNextRender(() => {
      void Promise.all([import('./hero-player'), import('./hero-timeline')]).then(
        ([{ HeroPlayer }, timeline]) => {
          if (destroyed || !HeroPlayer.isSupported()) {
            return;
          }

          const player = new HeroPlayer(this.host.nativeElement, timeline.HERO_TRACKS, {
            cycleMs: timeline.HERO_CYCLE_MS,
            stillAtMs: timeline.HERO_CLOSING_FRAME_MS,
            reducedMotion: window.matchMedia?.('(prefers-reduced-motion: reduce)').matches ?? false,
          });

          player.start();
          stop = () => player.destroy();
        },
      );
    });
  }
}
