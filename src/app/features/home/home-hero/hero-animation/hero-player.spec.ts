import { afterEach, beforeEach, describe, expect, it, Mock, vi } from 'vitest';
import { HeroPlayer } from './hero-player';
import type { HeroFrame } from './hero-timeline';

const TRACKS: Record<string, readonly HeroFrame[]> = {
  fadeIn: [
    [0, { opacity: '0' }],
    [1, { opacity: '1' }],
  ],
  slide: [
    [0, { transform: 'translateX(0)' }, 'ease-in'],
    [1, { transform: 'translateX(10px)' }],
  ],
};
const OPTIONS = { cycleMs: 20000, stillAtMs: 14500, reducedMotion: false };

interface FakeAnimation {
  currentTime: number;
  startTime: number | null;
  pause: Mock;
  play: Mock;
  cancel: Mock;
}

describe('HeroPlayer', () => {
  let root: HTMLElement;
  let animations: FakeAnimation[];
  let animate: Mock<(keyframes: Keyframe[], options: KeyframeAnimationOptions) => FakeAnimation>;

  beforeEach(() => {
    root = document.createElement('div');
    root.innerHTML = '<p data-a="fadeIn"></p><p data-a="slide"></p><p data-a="unknown"></p><p></p>';
    animations = [];
    animate = vi.fn((_keyframes: Keyframe[], _options: KeyframeAnimationOptions) => {
      const animation: FakeAnimation = {
        currentTime: 0,
        startTime: null,
        pause: vi.fn(),
        play: vi.fn(),
        cancel: vi.fn(),
      };
      animations.push(animation);

      return animation;
    });
    Element.prototype.animate = animate as unknown as Element['animate'];
    vi.stubGlobal('requestAnimationFrame', vi.fn().mockReturnValue(1));
    vi.stubGlobal('cancelAnimationFrame', vi.fn());
  });

  afterEach(() => {
    vi.unstubAllGlobals();
    delete (Element.prototype as Partial<Element>).animate;
  });

  it('should animate every element that has a track, all with the loop timing', () => {
    new HeroPlayer(root, TRACKS, OPTIONS).start();

    expect(animate).toHaveBeenCalledTimes(2);
    expect(animate).toHaveBeenCalledWith(
      [
        { opacity: '0', offset: 0 },
        { opacity: '1', offset: 1 },
      ],
      { duration: 20000, easing: 'linear', fill: 'both', iterations: Infinity },
    );
    expect(animate.mock.calls[1][0][0]).toEqual({
      transform: 'translateX(0)',
      offset: 0,
      easing: 'ease-in',
    });
  });

  it('should start all animations at the same moment', () => {
    new HeroPlayer(root, TRACKS, OPTIONS).start();

    expect(animations[0].startTime).not.toBeNull();
    expect(animations[1].startTime).toBe(animations[0].startTime);
  });

  it('should show a still and not run the frame loop when reduced motion is preferred', () => {
    new HeroPlayer(root, TRACKS, { ...OPTIONS, reducedMotion: true }).start();

    expect(animations.every((animation) => animation.pause.mock.calls.length === 1)).toBe(true);
    expect(animations.every((animation) => animation.currentTime === 14500)).toBe(true);
    expect(requestAnimationFrame).not.toHaveBeenCalled();
  });

  it('should pause while the page is hidden and resume afterwards', () => {
    const visibility = vi.spyOn(document, 'visibilityState', 'get').mockReturnValue('hidden');
    new HeroPlayer(root, TRACKS, OPTIONS).start();

    document.dispatchEvent(new Event('visibilitychange'));
    expect(animations.every((animation) => animation.pause.mock.calls.length === 1)).toBe(true);

    visibility.mockReturnValue('visible');
    document.dispatchEvent(new Event('visibilitychange'));
    expect(animations.every((animation) => animation.play.mock.calls.length === 1)).toBe(true);
  });

  it('should cancel the animations and stop listening when destroyed', () => {
    const player = new HeroPlayer(root, TRACKS, OPTIONS);
    player.start();
    player.destroy();

    expect(animations.every((animation) => animation.cancel.mock.calls.length === 1)).toBe(true);
    expect(cancelAnimationFrame).toHaveBeenCalled();

    document.dispatchEvent(new Event('visibilitychange'));
    expect(animations.every((animation) => animation.pause.mock.calls.length === 0)).toBe(true);
  });
});
