import { HeroNetwork } from './hero-network';
import { HeroSpark } from './hero-spark';
import type { HeroFrame } from './hero-timeline';

export interface HeroPlayerOptions {
  /** Length of one loop (film + closing frame + fade-out). */
  readonly cycleMs: number;
  /** Still shown instead of the film when the user prefers reduced motion. */
  readonly stillAtMs: number;
  readonly reducedMotion: boolean;
}

/**
 * Plays the hero film. Every element marked with `data-a` gets its track from the timeline as a
 * Web Animation; all animations share one start time, so the scenes stay in sync. The two canvas
 * effects are drawn from the same clock. Playback pauses while the film is off screen or the tab
 * is hidden.
 */
export class HeroPlayer {
  private readonly animations: Animation[] = [];
  private readonly network: HeroNetwork | null;
  private readonly spark: HeroSpark | null;
  private readonly cleanup: (() => void)[] = [];
  private frameRequest = 0;
  private firstLoop = true;
  private offScreen = false;
  private pageHidden = false;
  private paused = false;

  constructor(
    private readonly root: HTMLElement,
    private readonly tracks: Readonly<Record<string, readonly HeroFrame[]>>,
    private readonly options: HeroPlayerOptions,
  ) {
    const networkCanvas = root.querySelector<HTMLCanvasElement>('canvas.net');
    const sparkCanvas = root.querySelector<HTMLCanvasElement>('canvas.spark');
    this.network = networkCanvas ? HeroNetwork.create(networkCanvas) : null;
    this.spark = sparkCanvas ? HeroSpark.create(sparkCanvas) : null;
  }

  /** The film needs the Web Animations API; without it the server-rendered first frame stays. */
  static isSupported(): boolean {
    return typeof Element !== 'undefined' && typeof Element.prototype.animate === 'function';
  }

  start(): void {
    const timing: KeyframeAnimationOptions = {
      duration: this.options.cycleMs,
      easing: 'linear',
      fill: 'both',
      iterations: Infinity,
    };

    this.root.querySelectorAll<HTMLElement | SVGElement>('[data-a]').forEach((element) => {
      const frames = this.tracks[element.dataset['a'] ?? ''];

      if (frames) {
        this.animations.push(element.animate(frames.map(toKeyframe), timing));
      }
    });

    this.watchSize();

    if (this.options.reducedMotion) {
      this.showStill(this.options.stillAtMs);

      return;
    }

    const now = timelineNow();
    this.animations.forEach((animation) => (animation.startTime = now));
    this.watchVisibility();
    this.requestFrame();
  }

  destroy(): void {
    cancelAnimationFrame(this.frameRequest);
    this.cleanup.forEach((release) => release());
    this.animations.forEach((animation) => animation.cancel());
    this.animations.length = 0;
  }

  /** Film time in seconds, taken from the shared animation clock. */
  private currentSeconds(): number {
    const time = this.animations[0]?.currentTime;
    const ms = typeof time === 'number' ? time : 0;

    return (ms % this.options.cycleMs) / 1000;
  }

  private showStill(ms: number): void {
    this.animations.forEach((animation) => {
      animation.pause();
      animation.currentTime = ms;
    });
    this.draw(ms / 1000);
  }

  private requestFrame(): void {
    this.frameRequest = requestAnimationFrame(() => {
      const seconds = this.currentSeconds();

      // The first loop starts sharp; after one second the film may fade like every later loop.
      if (this.firstLoop && seconds > 1) {
        this.root.querySelector('.film.first')?.classList.remove('first');
        this.firstLoop = false;
      }

      this.draw(seconds);
      this.requestFrame();
    });
  }

  private draw(seconds: number): void {
    this.network?.draw(seconds);
    this.spark?.draw(seconds);
  }

  private setPaused(paused: boolean): void {
    if (paused === this.paused) {
      return;
    }

    this.paused = paused;

    if (paused) {
      cancelAnimationFrame(this.frameRequest);
      this.animations.forEach((animation) => animation.pause());
    } else {
      this.animations.forEach((animation) => animation.play());
      this.requestFrame();
    }
  }

  private watchVisibility(): void {
    const update = () => this.setPaused(this.offScreen || this.pageHidden);

    if (typeof IntersectionObserver === 'function') {
      const observer = new IntersectionObserver(([entry]) => {
        this.offScreen = !entry.isIntersecting;
        update();
      });
      observer.observe(this.root);
      this.cleanup.push(() => observer.disconnect());
    }

    const onVisibility = () => {
      this.pageHidden = document.visibilityState === 'hidden';
      update();
    };
    document.addEventListener('visibilitychange', onVisibility);
    this.cleanup.push(() => document.removeEventListener('visibilitychange', onVisibility));
  }

  /** Canvas pixels follow the film size (up to 2× for sharp lines on high-density screens). */
  private watchSize(): void {
    const canvases = Array.from(this.root.querySelectorAll('canvas'));

    if (!canvases.length) {
      return;
    }

    const resize = () => {
      const { width, height } = this.root.getBoundingClientRect();
      const density = Math.min(2, window.devicePixelRatio || 1);
      canvases.forEach((canvas) => {
        canvas.width = Math.round(width * density);
        canvas.height = Math.round(height * density);
      });
      this.draw(this.currentSeconds());
    };

    resize();

    if (typeof ResizeObserver === 'function') {
      const observer = new ResizeObserver(resize);
      observer.observe(this.root);
      this.cleanup.push(() => observer.disconnect());
    }
  }
}

function toKeyframe([offset, style, easing]: HeroFrame): Keyframe {
  return easing ? { ...style, offset, easing } : { ...style, offset };
}

function timelineNow(): number {
  const time = document.timeline?.currentTime;

  return typeof time === 'number' ? time : performance.now();
}
