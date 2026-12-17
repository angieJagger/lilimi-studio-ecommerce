/** Pre-rendered glow and streak sprites shared by the canvas effects of the hero film. */

export type GradientStops = readonly (readonly [number, string])[];

export function createSprite(
  width: number,
  height: number,
  paint: (context: CanvasRenderingContext2D, width: number, height: number) => void,
): HTMLCanvasElement {
  const sprite = document.createElement('canvas');
  sprite.width = width;
  sprite.height = height;

  const context = sprite.getContext('2d');

  if (context) {
    paint(context, width, height);
  }

  return sprite;
}

/** Round glow: a radial gradient in a 128 × 128 sprite. */
export function radialSprite(stops: GradientStops): HTMLCanvasElement {
  return createSprite(128, 128, (context) => {
    const gradient = context.createRadialGradient(64, 64, 0, 64, 64, 64);
    stops.forEach(([offset, color]) => gradient.addColorStop(offset, color));
    context.fillStyle = gradient;
    context.fillRect(0, 0, 128, 128);
  });
}

/** Horizontal light line: colour runs along the sprite, the thickness fades out at the edges. */
export function lineSprite(
  width: number,
  height: number,
  stops: GradientStops,
  core = 0,
): HTMLCanvasElement {
  return createSprite(width, height, (context) => {
    const along = context.createLinearGradient(0, 0, width, 0);
    stops.forEach(([offset, color]) => along.addColorStop(offset, color));
    context.fillStyle = along;
    context.fillRect(0, 0, width, height);

    const across = context.createLinearGradient(0, 0, 0, height);
    across.addColorStop(0, 'rgba(0,0,0,0)');
    across.addColorStop(0.5 - core, 'rgba(0,0,0,1)');
    across.addColorStop(0.5 + core, 'rgba(0,0,0,1)');
    across.addColorStop(1, 'rgba(0,0,0,0)');
    context.globalCompositeOperation = 'destination-in';
    context.fillStyle = across;
    context.fillRect(0, 0, width, height);
  });
}

/** Small deterministic random generator (mulberry32), so the particles look the same on every visit. */
export function seededRandom(seed: number): () => number {
  let state = seed;

  return () => {
    state = (state + 0x6d2b79f5) | 0;
    let t = Math.imul(state ^ (state >>> 15), 1 | state);
    t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t;

    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
}
