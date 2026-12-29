import { lineSprite, radialSprite } from './hero-sprites';

/** The spark runs from 9.90 s to 12.05 s; its trail fades for another 0.36 s. */
const START_S = 9.9;
const END_S = 12.05;
const TRAIL_S = 0.36;
const DOT_SPACING = 21;
const STEP = 0.004;
/** Coil around the words: x advance per radian and start, in % of the frame width. */
const ADVANCE = 4.4;
const ORIGIN = -6;
/** [film time (s), mean x (%)]: the spark passes each word when its letters light up. */
const PACE: readonly (readonly [number, number])[] = [
  [9.92, -8],
  [10.15, 17],
  [10.9, 38],
  [11.35, 64],
  [11.75, 90],
  [12.0, 110],
];

/**
 * A spark running along the chain around DESIGN DEVELOP GROW (scene 6). Only a short dotted trail
 * stays behind it: each dot lights up when the spark passes and fades out, so the whole chain is
 * never shown at once. Coordinates are in pixels of a 1280 × 720 frame.
 */
export class HeroSpark {
  private readonly angles: number[] = [];
  private readonly xs: number[] = [];
  private readonly ys: number[] = [];
  private readonly lengths: number[] = [];
  private readonly passTimes: number[] = [];
  private readonly passLengths: number[] = [];
  private readonly thetaAt = monotoneCurve(
    PACE.map(([t, x]) => [t, (x - ORIGIN) / ADVANCE] as const),
  );
  private readonly sparkGlow = radialSprite([
    [0, 'rgba(255,248,230,1)'],
    [0.18, 'rgba(255,230,180,.75)'],
    [0.45, 'rgba(255,196,120,.25)'],
    [1, 'rgba(255,170,90,0)'],
  ]);
  private readonly dotGlow = radialSprite([
    [0, 'rgba(235,245,255,.9)'],
    [0.35, 'rgba(180,220,255,.35)'],
    [1, 'rgba(150,200,255,0)'],
  ]);
  private readonly flare = lineSprite(256, 8, [
    [0, 'rgba(255,240,210,0)'],
    [0.5, 'rgba(255,250,240,1)'],
    [1, 'rgba(255,240,210,0)'],
  ]);
  private visible = false;

  private constructor(
    private readonly canvas: HTMLCanvasElement,
    private readonly context: CanvasRenderingContext2D,
  ) {
    let length = 0;

    for (let theta = -1; theta <= 28; theta += STEP) {
      const [x, y] = coil(theta);
      const last = this.xs.length - 1;

      if (last >= 0) {
        length += Math.hypot(x - this.xs[last], y - this.ys[last]);
      }

      this.angles.push(theta);
      this.xs.push(x);
      this.ys.push(y);
      this.lengths.push(length);
    }

    for (let t = START_S; t <= END_S; t += 0.002) {
      this.passTimes.push(t);
      this.passLengths.push(this.lengthAt(this.thetaAt(t)));
    }
  }

  static create(canvas: HTMLCanvasElement): HeroSpark | null {
    const context = canvas.getContext('2d');

    return context ? new HeroSpark(canvas, context) : null;
  }

  /** Draws the spark at film time `t` (seconds); clears the canvas outside the effect. */
  draw(t: number): void {
    const { canvas, context: ctx } = this;
    const width = canvas.width;
    const height = canvas.height;
    const scale = width / 1280;

    if (t < START_S || t > END_S + TRAIL_S + 0.05) {
      if (this.visible) {
        ctx.setTransform(1, 0, 0, 1, 0, 0);
        ctx.clearRect(0, 0, width, height);
        this.visible = false;
      }

      return;
    }

    this.visible = true;
    ctx.setTransform(1, 0, 0, 1, 0, 0);
    ctx.clearRect(0, 0, width, height);
    ctx.globalCompositeOperation = 'lighter';
    const head = this.lengthAt(this.thetaAt(Math.min(t, END_S)));
    this.drawTrail(t, head, scale);
    this.drawSparkles(t, scale);

    if (t <= END_S) {
      this.drawHead(t, head, scale);
    }

    ctx.globalAlpha = 1;
    ctx.globalCompositeOperation = 'source-over';
  }

  private drawTrail(t: number, head: number, scale: number): void {
    const ctx = this.context;
    ctx.lineCap = 'round';

    for (let n = Math.floor(head / DOT_SPACING); n >= 0; n--) {
      const along = n * DOT_SPACING;
      const age = t - this.passTime(along);

      if (age > TRAIL_S) {
        break;
      }

      if (age < 0) {
        continue;
      }

      const [x, y, angle] = this.pointAt(along);
      const fresh = 1 - age / TRAIL_S;
      const alpha = fresh ** 1.3;
      const glow = 17 * scale;
      const half = (4.5 + 1.5 * fresh) * scale;
      const px = x * scale;
      const py = y * scale;

      ctx.globalAlpha = alpha * 0.6;
      ctx.drawImage(this.dotGlow, px - glow, py - glow, glow * 2, glow * 2);
      ctx.globalAlpha = alpha;
      ctx.strokeStyle = fresh > 0.7 ? 'rgb(255,244,222)' : 'rgb(222,240,255)';
      ctx.lineWidth = (4.8 + 2 * fresh) * scale;
      ctx.beginPath();
      ctx.moveTo(px - Math.cos(angle) * half, py - Math.sin(angle) * half);
      ctx.lineTo(px + Math.cos(angle) * half, py + Math.sin(angle) * half);
      ctx.stroke();
    }
  }

  /** Small sparks shed by the head; derived from time only, so seeking shows the same picture. */
  private drawSparkles(t: number, scale: number): void {
    const ctx = this.context;

    for (let birth = Math.floor((t - 0.45) / 0.02); birth <= Math.floor(t / 0.02); birth++) {
      const born = birth * 0.02;
      const age = t - born;

      if (born < START_S + 0.02 || born > END_S || age < 0 || age > 0.45) {
        continue;
      }

      const [x, y] = this.pointAt(this.lengthAt(this.thetaAt(born)));
      const angle = noise(birth) * Math.PI * 2;
      const speed = (40 + 110 * noise(birth + 7)) * scale;
      const size = (1 + 1.8 * noise(birth + 13)) * scale;
      const px = x * scale + Math.cos(angle) * speed * age;
      const py = y * scale + Math.sin(angle) * speed * age + 38 * scale * age * age;

      ctx.globalAlpha = (1 - age / 0.45) ** 2;
      ctx.drawImage(this.dotGlow, px - size * 4, py - size * 4, size * 8, size * 8);
    }
  }

  private drawHead(t: number, head: number, scale: number): void {
    const ctx = this.context;
    const [x, y] = this.pointAt(head);
    const px = x * scale;
    const py = y * scale;
    const twinkle = 0.75 + 0.25 * Math.sin(t * 47);
    const glow = 64 * scale * twinkle;

    ctx.globalAlpha = 1;
    ctx.drawImage(this.sparkGlow, px - glow, py - glow, glow * 2, glow * 2);
    ctx.drawImage(this.sparkGlow, px - glow * 0.45, py - glow * 0.45, glow * 0.9, glow * 0.9);

    ctx.globalAlpha = 0.95 * twinkle;
    ctx.save();
    ctx.translate(px, py);
    ctx.rotate(t * 1.3);
    ctx.drawImage(this.flare, -78 * scale, -2.6 * scale, 156 * scale, 5.2 * scale);
    ctx.rotate(Math.PI / 2);
    ctx.drawImage(this.flare, -48 * scale, -2.1 * scale, 96 * scale, 4.2 * scale);
    ctx.restore();

    ctx.globalAlpha = 1;
    ctx.fillStyle = '#fffdf6';
    ctx.beginPath();
    ctx.arc(px, py, 5.2 * scale, 0, Math.PI * 2);
    ctx.fill();
  }

  /** Distance along the chain at coil angle `theta`. */
  private lengthAt(theta: number): number {
    const i = Math.max(0, Math.min(this.angles.length - 2, Math.floor((theta + 1) / STEP)));
    const f = (theta - this.angles[i]) / STEP;

    return this.lengths[i] + (this.lengths[i + 1] - this.lengths[i]) * f;
  }

  /** Point and direction at distance `along` the chain. */
  private pointAt(along: number): [number, number, number] {
    const hi = upperIndex(this.lengths, along);
    const lo = Math.max(0, hi - 1);
    const f = (along - this.lengths[lo]) / Math.max(1e-6, this.lengths[hi] - this.lengths[lo]);
    const dx = this.xs[hi] - this.xs[lo];
    const dy = this.ys[hi] - this.ys[lo];

    return [this.xs[lo] + dx * f, this.ys[lo] + dy * f, Math.atan2(dy, dx)];
  }

  /** Film time at which the spark passes distance `along`. */
  private passTime(along: number): number {
    if (along <= this.passLengths[0]) {
      return this.passTimes[0];
    }

    if (along >= this.passLengths[this.passLengths.length - 1]) {
      return Number.POSITIVE_INFINITY;
    }

    return this.passTimes[upperIndex(this.passLengths, along) - 1];
  }
}

/** Coil around the text line; loops get smaller to the right (perspective). Pixels of 1280 × 720. */
function coil(theta: number): [number, number] {
  const u = Math.min(1, Math.max(0, theta / 26));
  const rx = 12 - 3 * u;
  const ry = 19 - 6 * u;

  return [
    (ORIGIN + ADVANCE * theta + rx * Math.sin(theta)) * 12.8,
    (49.5 - ry * Math.cos(theta)) * 7.2,
  ];
}

/** First index whose value is >= `value` in an ascending array. */
function upperIndex(values: readonly number[], value: number): number {
  let lo = 0;
  let hi = values.length - 1;

  while (hi - lo > 1) {
    const mid = (lo + hi) >> 1;

    if (values[mid] < value) {
      lo = mid;
    } else {
      hi = mid;
    }
  }

  return hi;
}

function noise(n: number): number {
  const x = Math.sin(n * 127.1 + 311.7) * 43758.5453;

  return x - Math.floor(x);
}

/** Smooth monotone curve through the points (Fritsch–Carlson), extended linearly at both ends. */
function monotoneCurve(points: readonly (readonly [number, number])[]): (x: number) => number {
  const n = points.length;
  const slopes: number[] = [];
  const tangents: number[] = [];

  for (let i = 0; i < n - 1; i++) {
    slopes.push((points[i + 1][1] - points[i][1]) / (points[i + 1][0] - points[i][0]));
  }

  tangents.push(slopes[0]);

  for (let i = 1; i < n - 1; i++) {
    tangents.push(slopes[i - 1] * slopes[i] <= 0 ? 0 : (slopes[i - 1] + slopes[i]) / 2);
  }

  tangents.push(slopes[n - 2]);

  for (let i = 0; i < n - 1; i++) {
    if (slopes[i] === 0) {
      tangents[i] = 0;
      tangents[i + 1] = 0;
      continue;
    }

    const a = tangents[i] / slopes[i];
    const b = tangents[i + 1] / slopes[i];
    const h = a * a + b * b;

    if (h > 9) {
      const k = 3 / Math.sqrt(h);
      tangents[i] = k * a * slopes[i];
      tangents[i + 1] = k * b * slopes[i];
    }
  }

  return (x) => {
    if (x <= points[0][0]) {
      return points[0][1] + tangents[0] * (x - points[0][0]);
    }

    if (x >= points[n - 1][0]) {
      return points[n - 1][1] + tangents[n - 1] * (x - points[n - 1][0]);
    }

    let i = 0;

    while (x > points[i + 1][0]) {
      i++;
    }

    const h = points[i + 1][0] - points[i][0];
    const s = (x - points[i][0]) / h;
    const s2 = s * s;
    const s3 = s2 * s;

    return (
      (2 * s3 - 3 * s2 + 1) * points[i][1] +
      (s3 - 2 * s2 + s) * h * tangents[i] +
      (-2 * s3 + 3 * s2) * points[i + 1][1] +
      (s3 - s2) * h * tangents[i + 1]
    );
  };
}
