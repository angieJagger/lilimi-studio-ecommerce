import { ComponentFixture, TestBed } from '@angular/core/testing';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { HeroAnimation } from './hero-animation';
import { HERO_CLOSING_FRAME_MS, HERO_TRACKS } from './hero-timeline';

describe('HeroAnimation', () => {
  let fixture: ComponentFixture<HeroAnimation>;

  beforeEach(async () => {
    vi.spyOn(HTMLCanvasElement.prototype, 'getContext').mockReturnValue(null);

    await TestBed.configureTestingModule({
      imports: [HeroAnimation],
    }).compileComponents();
  });

  afterEach(() => {
    vi.restoreAllMocks();
    vi.unstubAllGlobals();
    delete (Element.prototype as Partial<Element>).animate;
  });

  async function render(): Promise<HTMLElement> {
    fixture = TestBed.createComponent(HeroAnimation);
    fixture.detectChanges();
    await fixture.whenStable();

    return fixture.nativeElement;
  }

  it('should render the first frame: the tablet scene visible, later scenes hidden', async () => {
    const host = await render();

    expect(host.querySelectorAll('section.sc')).toHaveLength(9);
    expect(host.querySelector<HTMLElement>('.s1')?.style.opacity).toBe('1');
    expect(host.querySelector<HTMLElement>('.s2')?.style.opacity).toBe('0');
    expect(host.querySelector('.tab .tl-name')?.textContent).toBe('Lilimi Studio');
  });

  it('should have a timeline track for every animated element', async () => {
    const host = await render();
    const names = Array.from(
      host.querySelectorAll<HTMLElement>('[data-a]'),
      (el) => el.dataset['a'],
    );

    expect(names.length).toBeGreaterThan(70);
    expect(names.filter((name) => !name || !HERO_TRACKS[name])).toEqual([]);
  });

  it('should show the closing frame as a still when reduced motion is preferred', async () => {
    const animation = {
      currentTime: 0,
      startTime: 0,
      pause: vi.fn(),
      play: vi.fn(),
      cancel: vi.fn(),
    };
    const animate = vi.fn().mockReturnValue(animation);
    Element.prototype.animate = animate as unknown as Element['animate'];
    vi.stubGlobal('matchMedia', vi.fn().mockReturnValue({ matches: true }));

    await render();
    await vi.waitFor(() => expect(animate).toHaveBeenCalled());

    expect(animation.pause).toHaveBeenCalled();
    expect(animation.currentTime).toBe(HERO_CLOSING_FRAME_MS);

    fixture.destroy();

    expect(animation.cancel).toHaveBeenCalled();
  });
});
