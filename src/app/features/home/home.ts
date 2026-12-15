import {
  afterNextRender,
  Component,
  computed,
  DestroyRef,
  ElementRef,
  inject,
  signal,
  viewChild,
} from '@angular/core';
import { RouterLink } from '@angular/router';
import { toSignal } from '@angular/core/rxjs-interop';
import { TranslocoPipe, TranslocoService } from '@jsverse/transloco';
import { ProductCard } from '../../shared/components/product-card/product-card';
import { additionalStudioServices, type primaryStudioServices } from '../../shared/studio-services';
import { ProductCatalogService } from '../products/product-catalog.service';

@Component({
  imports: [TranslocoPipe, RouterLink, ProductCard],
  selector: 'app-home',
  styleUrl: './home.scss',
  templateUrl: './home.html',
})
export class Home {
  protected readonly transloco = inject(TranslocoService);

  protected readonly catalog = inject(ProductCatalogService);

  private readonly activeLanguage = toSignal(this.transloco.langChanges$, {
    initialValue: this.transloco.getActiveLang(),
  });

  protected readonly language = computed<'pl' | 'en'>(() =>
    this.activeLanguage() === 'en' ? 'en' : 'pl',
  );

  protected readonly featuredProducts = computed(() =>
    ['pattern-001', 'embroidered-002', 'pattern-002'].flatMap((id) => {
      const product = this.catalog.productsById().get(id);

      return product ? [product] : [];
    }),
  );

  protected readonly additionalServices = additionalStudioServices;
  protected readonly serviceCards = [
    { id: 'websites', section: 'websites' },
    { id: 'stores', section: 'stores' },
    { id: 'automation', section: 'maintenance' },
    { id: 'maintenance', section: 'maintenance' },
  ] as const satisfies readonly {
    id: string;
    section: (typeof primaryStudioServices)[number]['id'];
  }[];

  /** How long the closing frame stays on screen before the hero film replays. */
  private static readonly heroReplayDelayMs = 6000;
  /** Length of the fade-out before the replay (keep in sync with the CSS transition). */
  private static readonly heroFadeMs = 450;

  protected readonly restarting = signal(false);
  private readonly heroVideo = viewChild<ElementRef<HTMLVideoElement>>('heroVideo');
  private replayTimer: ReturnType<typeof setTimeout> | undefined;

  constructor() {
    inject(DestroyRef).onDestroy(() => clearTimeout(this.replayTimer));

    // Play the film in the browser. With reduced motion it never plays: the closing frame is shown.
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

    // Refresh an earlier catalog snapshot when returning after product edits.
    if (this.catalog.state().status !== 'loading') {
      this.catalog.reload();
    }
  }

  /** Called when the film ends: hold the closing frame, fade out, then play again from the start. */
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
      }, Home.heroFadeMs);
    }, Home.heroReplayDelayMs);
  }

  private play(video: HTMLVideoElement): void {
    if (typeof video.play === 'function') {
      void Promise.resolve(video.play()).catch(() => undefined);
    }
  }
}
