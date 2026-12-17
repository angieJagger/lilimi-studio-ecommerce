import { lineSprite, radialSprite, seededRandom } from './hero-sprites';

/** Scene 2 runs from 2.74 s to 5.20 s of the film. */
const START_S = 2.74;
const END_S = 5.2;
const DEPTH = 5;
const NEAR = 0.3;
const TAU = Math.PI * 2;
const STREAK_COLORS = [
  [0, 'rgba(90,30,220,0)'],
  [0.45, 'rgba(112,46,240,.55)'],
  [0.86, 'rgba(150,92,255,.95)'],
  [0.965, 'rgba(236,218,255,1)'],
  [1, 'rgba(255,255,255,0)'],
] as const;

interface NetworkNode {
  readonly x: number;
  readonly y: number;
  readonly z: number;
  readonly size: number;
  readonly ring: boolean;
}

interface Streak {
  readonly angle: number;
  readonly phase: number;
  readonly speed: number;
  readonly length: number;
  readonly brightness: number;
  readonly kind: 0 | 1 | 2;
}

/**
 * Flight through the purple network (scene 2): nodes and links in 3D, dust, and light streaks
 * rushing past. The camera speeds up towards the end, when the text flies at the viewer.
 */
export class HeroNetwork {
  private readonly nodes: NetworkNode[] = [];
  private readonly links: [number, number][] = [];
  private readonly dust: { x: number; y: number; z: number; size: number }[] = [];
  private readonly streaks: Streak[] = [];
  private readonly glow = radialSprite([
    [0, 'rgba(255,255,255,1)'],
    [0.16, 'rgba(255,255,255,1)'],
    [0.24, 'rgba(236,222,255,.85)'],
    [0.4, 'rgba(172,112,255,.36)'],
    [0.7, 'rgba(128,58,240,.09)'],
    [1, 'rgba(120,50,230,0)'],
  ]);
  private readonly bokeh = radialSprite([
    [0, 'rgba(246,238,255,.95)'],
    [0.45, 'rgba(225,205,255,.8)'],
    [0.7, 'rgba(180,130,255,.35)'],
    [0.86, 'rgba(150,90,255,.1)'],
    [1, 'rgba(140,80,255,0)'],
  ]);
  private readonly streakThin = lineSprite(256, 8, STREAK_COLORS, 0.15);
  private readonly streakSoft = lineSprite(256, 32, STREAK_COLORS);
  private visible = false;

  private constructor(
    private readonly canvas: HTMLCanvasElement,
    private readonly context: CanvasRenderingContext2D,
  ) {
    const random = seededRandom(11);

    for (let i = 0; i < 72; i++) {
      const ring = random() < 0.32;
      this.nodes.push({
        x: (random() * 2 - 1) * 1.1,
        y: (random() * 2 - 1) * 0.62,
        z: random() * DEPTH,
        size: random(),
        ring,
      });
    }

    this.nodes.forEach((a, i) => {
      const nearest = this.nodes
        .map((b, j): [number, number] => [
          j,
          (a.x - b.x) ** 2 + (a.y - b.y) ** 2 + ((a.z - b.z) * 0.42) ** 2,
        ])
        .filter(([j]) => j !== i)
        .sort((p, q) => p[1] - q[1]);

      for (const [j, distance] of nearest.slice(0, 3)) {
        if (distance < 0.42 && i < j) {
          this.links.push([i, j]);
        }
      }
    });

    for (let i = 0; i < 200; i++) {
      this.dust.push({
        x: (random() * 2 - 1) * 1.7,
        y: random() * 2 - 1,
        z: random() * DEPTH,
        size: random(),
      });
    }

    for (let i = 0; i < 320; i++) {
      const kind = random();
      this.streaks.push({
        angle: random() * TAU,
        phase: random(),
        speed: 0.55 + random() * 0.9,
        length: random(),
        brightness: random(),
        kind: kind < 0.09 ? 2 : kind < 0.4 ? 1 : 0,
      });
    }
  }

  static create(canvas: HTMLCanvasElement): HeroNetwork | null {
    const context = canvas.getContext('2d');

    return context ? new HeroNetwork(canvas, context) : null;
  }

  /** Draws the scene at film time `t` (seconds); clears the canvas outside the scene. */
  draw(t: number): void {
    const { canvas, context: ctx } = this;
    const width = canvas.width;
    const height = canvas.height;

    if (t < START_S || t > END_S) {
      if (this.visible) {
        ctx.setTransform(1, 0, 0, 1, 0, 0);
        ctx.clearRect(0, 0, width, height);
        this.visible = false;
      }

      return;
    }

    this.visible = true;
    const u = t - START_S;
    const travel = 0.42 * u + 0.85 * Math.max(0, u - 1.55) ** 3 + 1.6 * Math.max(0, u - 2.15) ** 2;
    const scale = width / 1280;
    const cx = width * 0.505;
    const cy = height * 0.49;
    const focal = width * 0.6;

    ctx.setTransform(1, 0, 0, 1, 0, 0);
    ctx.clearRect(0, 0, width, height);
    ctx.globalCompositeOperation = 'lighter';
    this.drawStreaks(travel, u, scale, cx, cy, Math.hypot(width, height) * 0.55);
    ctx.setTransform(1, 0, 0, 1, 0, 0);

    const projected = this.nodes.map((node) => {
      const depth = wrapDepth(node.z - travel);
      const alpha = Math.min(1, (DEPTH + NEAR - depth) / 1.3) * Math.min(1, (depth - NEAR) / 0.1);

      return {
        x: cx + (node.x / depth) * focal,
        y: cy + (node.y / depth) * focal,
        depth,
        alpha,
        node,
      };
    });

    ctx.lineCap = 'round';

    for (const pass of [0, 1]) {
      for (const [i, j] of this.links) {
        const a = projected[i];
        const b = projected[j];
        const alpha = Math.min(a.alpha, b.alpha);

        if (Math.abs(a.depth - b.depth) > 1.6 || alpha <= 0) {
          continue;
        }

        const lineWidth = Math.max(1, 2.3 / ((a.depth + b.depth) / 2) ** 0.75) * scale;
        ctx.strokeStyle = pass ? 'rgb(158,102,255)' : 'rgb(120,50,255)';
        ctx.globalAlpha = (pass ? 0.55 : 0.3) * alpha;
        ctx.lineWidth = pass ? lineWidth : lineWidth * 4;
        ctx.beginPath();
        ctx.moveTo(a.x, a.y);
        ctx.lineTo(b.x, b.y);
        ctx.stroke();
      }
    }

    for (const speck of this.dust) {
      const depth = wrapDepth(speck.z - travel);
      const radius = ((0.5 + 1.2 * speck.size) / Math.sqrt(depth)) * scale;
      ctx.globalAlpha = Math.min(1, (DEPTH + NEAR - depth) / 1.4) * 0.7;
      ctx.drawImage(
        this.glow,
        cx + (speck.x / depth) * focal - radius * 4,
        cy + (speck.y / depth) * focal - radius * 4,
        radius * 8,
        radius * 8,
      );
    }

    for (const p of projected) {
      if (p.alpha <= 0) {
        continue;
      }

      const core = Math.min(40, Math.max(2.2, (7 + 5.5 * p.node.size) / p.depth ** 0.9)) * scale;

      if (p.depth < 0.95) {
        const radius = core * 6;
        ctx.globalAlpha = Math.min(0.85, (p.alpha * (0.95 - p.depth)) / 0.55);
        ctx.drawImage(this.bokeh, p.x - radius, p.y - radius, radius * 2, radius * 2);
      }

      ctx.globalAlpha = p.alpha;
      ctx.drawImage(this.glow, p.x - core * 6, p.y - core * 6, core * 12, core * 12);

      if (p.node.ring) {
        ctx.globalCompositeOperation = 'source-over';
        ctx.globalAlpha = p.alpha * 0.95;
        ctx.strokeStyle = '#f3ecff';
        ctx.lineWidth = Math.max(1.1 * scale, core * 0.42);
        ctx.beginPath();
        ctx.arc(p.x, p.y, core * 2.1, 0, TAU);
        ctx.stroke();
        ctx.globalCompositeOperation = 'lighter';
      }
    }

    ctx.globalAlpha = 1;
    ctx.globalCompositeOperation = 'source-over';
  }

  private drawStreaks(
    travel: number,
    u: number,
    scale: number,
    cx: number,
    cy: number,
    reach: number,
  ): void {
    const ctx = this.context;
    const rush = 1 + 3 * Math.max(0, u - 1.95) ** 2;

    for (const streak of this.streaks) {
      const p = (streak.phase + travel * streak.speed * 0.2) % 1;
      const head = reach * (0.24 + 0.92 * p ** 1.3);
      const tail = Math.max(
        reach * 0.17,
        head - reach * (0.1 + 0.38 * streak.length) * (0.5 + p) * rush,
      );
      const length = head - tail;

      if (length < 2) {
        continue;
      }

      const soft = streak.kind === 2;
      const thickness = (soft ? 7.5 : streak.kind === 1 ? 2.6 : 1.4) * (0.6 + 0.8 * p) * scale;
      const cos = Math.cos(streak.angle);
      const sin = Math.sin(streak.angle);
      ctx.globalAlpha = Math.min(1, p * 4) * (soft ? 0.32 : 0.5 + 0.5 * streak.brightness);
      ctx.setTransform(cos, sin, -sin, cos, cx + cos * tail, cy + sin * tail);
      ctx.drawImage(
        soft ? this.streakSoft : this.streakThin,
        0,
        -thickness * (soft ? 2 : 1),
        length,
        thickness * (soft ? 4 : 2),
      );
    }
  }
}

/** Depth of a point after the camera moved by `z`, wrapped so the network never runs out. */
function wrapDepth(z: number): number {
  return (((z % DEPTH) + DEPTH) % DEPTH) + NEAR;
}
