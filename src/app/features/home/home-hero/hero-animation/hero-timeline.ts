// Timeline of the hero film, measured frame by frame against the original video.
// A track's name matches a data-a attribute in the templates. Each frame is
// [offset in the loop 0..1, CSS properties, easing of the segment that starts here].

export type HeroFrame = readonly [number, Readonly<Record<string, string>>, string?];

/** Film (14.875 s) + closing frame held for 6 s + 0.45 s fade-out. */
export const HERO_CYCLE_MS = 21325;

/** Moment of the closing frame, shown as a still when the user prefers reduced motion. */
export const HERO_CLOSING_FRAME_MS = 14500;

export const HERO_TRACKS: Readonly<Record<string, readonly HeroFrame[]>> = {
  tabPose: [
    [
      0,
      { transform: 'translate3d(0.455cqw,-9.364cqw,-2.316cqw) rotateZ(3.48deg) rotateX(12.19deg)' },
    ],
    [
      0.00196,
      { transform: 'translate3d(0.196cqw,-8.645cqw,-2.116cqw) rotateZ(2.98deg) rotateX(11.88deg)' },
    ],
    [
      0.00586,
      {
        transform: 'translate3d(-0.320cqw,-7.207cqw,-1.716cqw) rotateZ(1.98deg) rotateX(11.27deg)',
      },
    ],
    [
      0.01368,
      { transform: 'translate3d(-0.803cqw,-4.448cqw,-0.734cqw) rotateZ(0.52deg) rotateX(9.93deg)' },
    ],
    [
      0.01954,
      {
        transform: 'translate3d(-0.696cqw,-2.916cqw,-0.647cqw) rotateZ(-0.32deg) rotateX(8.86deg)',
      },
    ],
    [
      0.0254,
      {
        transform: 'translate3d(-0.409cqw,-1.817cqw,-0.470cqw) rotateZ(-1.27deg) rotateX(9.49deg)',
      },
    ],
    [
      0.03713,
      {
        transform: 'translate3d(-0.205cqw,-0.761cqw,-0.227cqw) rotateZ(-0.42deg) rotateX(9.34deg)',
      },
    ],
    [
      0.04885,
      { transform: 'translate3d(0.008cqw,-0.512cqw,0.158cqw) rotateZ(0.02deg) rotateX(12.16deg)' },
    ],
    [
      0.06057,
      { transform: 'translate3d(0.059cqw,-0.175cqw,0.365cqw) rotateZ(0.18deg) rotateX(17.69deg)' },
    ],
    [
      0.0723,
      { transform: 'translate3d(0.102cqw,-0.040cqw,2.717cqw) rotateZ(0.11deg) rotateX(19.64deg)' },
    ],
    [
      0.08402,
      { transform: 'translate3d(0.138cqw,-0.034cqw,6.006cqw) rotateZ(0.25deg) rotateX(19.64deg)' },
    ],
    [
      0.09574,
      { transform: 'translate3d(0.136cqw,-0.086cqw,10.653cqw) rotateZ(0.18deg) rotateX(19.02deg)' },
    ],
    [
      0.10747,
      { transform: 'translate3d(0.195cqw,-0.352cqw,15.596cqw) rotateZ(0.18deg) rotateX(19.86deg)' },
    ],
    [
      0.11919,
      { transform: 'translate3d(0.173cqw,-0.338cqw,21.998cqw) rotateZ(0.31deg) rotateX(19.13deg)' },
    ],
    [
      0.12505,
      { transform: 'translate3d(0.187cqw,-0.341cqw,25.671cqw) rotateZ(0.34deg) rotateX(18.73deg)' },
    ],
    [
      0.127,
      { transform: 'translate3d(0.182cqw,-0.423cqw,29.510cqw) rotateZ(0.27deg) rotateX(18.7deg)' },
    ],
    [
      0.12896,
      { transform: 'translate3d(0.182cqw,-0.423cqw,38.133cqw) rotateZ(0.27deg) rotateX(16deg)' },
    ],
    [
      0.13091,
      { transform: 'translate3d(0.182cqw,-0.423cqw,50.953cqw) rotateZ(0.27deg) rotateX(12deg)' },
    ],
    [
      0.13286,
      { transform: 'translate3d(0.182cqw,-0.423cqw,64.508cqw) rotateZ(0.27deg) rotateX(8deg)' },
    ],
    [
      0.13482,
      { transform: 'translate3d(0.182cqw,-0.423cqw,76.242cqw) rotateZ(0.27deg) rotateX(4.5deg)' },
    ],
    [
      0.13677,
      { transform: 'translate3d(0.182cqw,-0.423cqw,85.922cqw) rotateZ(0.27deg) rotateX(2deg)' },
    ],
    [
      0.13872,
      { transform: 'translate3d(0.182cqw,-0.423cqw,93.602cqw) rotateZ(0.27deg) rotateX(0.5deg)' },
    ],
    [
      0.14068,
      { transform: 'translate3d(0.182cqw,-0.423cqw,99.836cqw) rotateZ(0.27deg) rotateX(0deg)' },
    ],
    [
      0.14264,
      { transform: 'translate3d(0.182cqw,-0.423cqw,104.672cqw) rotateZ(0.27deg) rotateX(0deg)' },
    ],
    [
      0.14459,
      { transform: 'translate3d(0.182cqw,-0.423cqw,108.375cqw) rotateZ(0.27deg) rotateX(0deg)' },
    ],
    [1, { transform: 'translate3d(0.182cqw,-0.423cqw,108.375cqw) rotateZ(0.27deg) rotateX(0deg)' }],
  ],
  s1Vis: [
    [0, { opacity: '1' }],
    [0.13599, { opacity: '1' }],
    [0.14349, { opacity: '0' }],
    [1, { opacity: '0' }],
  ],
  s1Env: [
    [0, { transform: 'scale(1)' }],
    [0.04689, { transform: 'scale(1.0)' }],
    [0.07222, { transform: 'scale(1.015)' }],
    [0.08394, { transform: 'scale(1.028)' }],
    [0.09566, { transform: 'scale(1.043)' }],
    [0.10739, { transform: 'scale(1.062)' }],
    [0.11911, { transform: 'scale(1.08)' }],
    [0.12506, { transform: 'scale(1.115)' }],
    [0.12699, { transform: 'scale(1.138)' }],
    [0.12896, { transform: 'scale(1.225)' }],
    [0.13093, { transform: 'scale(1.357)' }],
    [0.13285, { transform: 'scale(1.55)' }],
    [0.13482, { transform: 'scale(1.8)' }],
    [1, { transform: 'scale(1.8)' }],
  ],
  s1Blur: [
    [0, { filter: 'blur(0px)' }],
    [0.12661, { filter: 'blur(0px)' }],
    [0.13083, { filter: 'blur(4px)' }],
    [0.13271, { filter: 'blur(1.6px)' }],
    [0.13834, { filter: 'blur(2.5px)' }],
    [1, { filter: 'blur(2.5px)' }],
  ],
  bodyOp: [
    [0, { opacity: '1' }],
    [0.13271, { opacity: '1' }],
    [0.13599, { opacity: '0' }],
    [1, { opacity: '0' }],
  ],
  logoOp: [
    [0, { opacity: '1' }],
    [0.13505, { opacity: '1' }],
    [0.14162, { opacity: '0' }],
    [1, { opacity: '0' }],
  ],
  contactOp: [
    [0, { opacity: '1' }],
    [0.09379, { opacity: '1' }],
    [0.09801, { opacity: '0' }],
    [1, { opacity: '0' }],
  ],
  reflPose: [
    [0, { transform: 'translateY(17.344cqw)', opacity: '0.45', filter: 'blur(6px)' }],
    [0.00586, { transform: 'translateY(14.219cqw)', opacity: '0.55', filter: 'blur(5px)' }],
    [0.01369, { transform: 'translateY(8.281cqw)', opacity: '0.7', filter: 'blur(3.5px)' }],
    [0.01955, { transform: 'translateY(5.000cqw)', opacity: '0.8', filter: 'blur(2.5px)' }],
    [0.02542, { transform: 'translateY(2.656cqw)', opacity: '0.9', filter: 'blur(1.5px)' }],
    [0.03714, { transform: 'translateY(0.469cqw)', opacity: '1', filter: 'blur(0.3px)' }],
    [0.04877, { transform: 'translateY(0.000cqw)', opacity: '1', filter: 'blur(0px)' }],
    [1, { transform: 'translateY(0.000cqw)', opacity: '1', filter: 'blur(0px)' }],
  ],
  handPose: [
    [
      0,
      { transform: 'translate(1.230cqw,-8.837cqw) rotate(3.335deg) scale(0.9851)', opacity: '1' },
    ],
    [
      0.00195,
      { transform: 'translate(0.857cqw,-8.266cqw) rotate(2.835deg) scale(0.9873)', opacity: '1' },
    ],
    [
      0.00391,
      { transform: 'translate(0.481cqw,-7.691cqw) rotate(2.335deg) scale(0.9895)', opacity: '1' },
    ],
    [
      0.00586,
      { transform: 'translate(0.103cqw,-7.111cqw) rotate(1.835deg) scale(0.9917)', opacity: '1' },
    ],
    [
      0.00782,
      { transform: 'translate(-0.104cqw,-6.554cqw) rotate(1.470deg) scale(0.9944)', opacity: '1' },
    ],
    [
      0.00977,
      { transform: 'translate(-0.313cqw,-5.993cqw) rotate(1.105deg) scale(0.9970)', opacity: '1' },
    ],
    [
      0.01172,
      { transform: 'translate(-0.524cqw,-5.428cqw) rotate(0.740deg) scale(0.9997)', opacity: '1' },
    ],
    [
      0.01368,
      { transform: 'translate(-0.736cqw,-4.858cqw) rotate(0.375deg) scale(1.0024)', opacity: '1' },
    ],
    [
      0.01563,
      { transform: 'translate(-0.779cqw,-4.422cqw) rotate(0.095deg) scale(1.0035)', opacity: '1' },
    ],
    [
      0.01758,
      { transform: 'translate(-0.822cqw,-3.985cqw) rotate(-0.185deg) scale(1.0045)', opacity: '1' },
    ],
    [
      0.01954,
      { transform: 'translate(-0.865cqw,-3.545cqw) rotate(-0.465deg) scale(1.0056)', opacity: '1' },
    ],
    [
      0.02149,
      { transform: 'translate(-0.866cqw,-3.202cqw) rotate(-0.781deg) scale(1.0056)', opacity: '1' },
    ],
    [
      0.02345,
      { transform: 'translate(-0.866cqw,-2.858cqw) rotate(-1.098deg) scale(1.0056)', opacity: '1' },
    ],
    [
      0.0254,
      { transform: 'translate(-0.866cqw,-2.513cqw) rotate(-1.415deg) scale(1.0055)', opacity: '1' },
    ],
    [
      0.02735,
      { transform: 'translate(-0.790cqw,-2.339cqw) rotate(-1.273deg) scale(1.0059)', opacity: '1' },
    ],
    [
      0.02931,
      { transform: 'translate(-0.714cqw,-2.165cqw) rotate(-1.132deg) scale(1.0063)', opacity: '1' },
    ],
    [
      0.03126,
      { transform: 'translate(-0.637cqw,-1.990cqw) rotate(-0.990deg) scale(1.0067)', opacity: '1' },
    ],
    [
      0.03322,
      { transform: 'translate(-0.561cqw,-1.815cqw) rotate(-0.848deg) scale(1.0070)', opacity: '1' },
    ],
    [
      0.03517,
      { transform: 'translate(-0.484cqw,-1.640cqw) rotate(-0.707deg) scale(1.0074)', opacity: '1' },
    ],
    [
      0.03712,
      { transform: 'translate(-0.408cqw,-1.465cqw) rotate(-0.565deg) scale(1.0078)', opacity: '1' },
    ],
    [
      0.03908,
      { transform: 'translate(-0.354cqw,-1.386cqw) rotate(-0.492deg) scale(1.0072)', opacity: '1' },
    ],
    [
      0.04103,
      { transform: 'translate(-0.300cqw,-1.306cqw) rotate(-0.418deg) scale(1.0066)', opacity: '1' },
    ],
    [
      0.04299,
      { transform: 'translate(-0.247cqw,-1.225cqw) rotate(-0.345deg) scale(1.0060)', opacity: '1' },
    ],
    [
      0.04494,
      { transform: 'translate(-0.193cqw,-1.143cqw) rotate(-0.272deg) scale(1.0054)', opacity: '1' },
    ],
    [
      0.04689,
      { transform: 'translate(-0.140cqw,-1.060cqw) rotate(-0.198deg) scale(1.0048)', opacity: '1' },
    ],
    [
      0.04885,
      { transform: 'translate(-0.087cqw,-0.976cqw) rotate(-0.125deg) scale(1.0042)', opacity: '1' },
    ],
    [
      0.0508,
      { transform: 'translate(-0.079cqw,-0.831cqw) rotate(-0.098deg) scale(1.0023)', opacity: '1' },
    ],
    [
      0.05275,
      { transform: 'translate(-0.072cqw,-0.683cqw) rotate(-0.072deg) scale(1.0004)', opacity: '1' },
    ],
    [
      0.05471,
      { transform: 'translate(-0.064cqw,-0.531cqw) rotate(-0.045deg) scale(0.9986)', opacity: '1' },
    ],
    [
      0.05666,
      { transform: 'translate(-0.057cqw,-0.375cqw) rotate(-0.018deg) scale(0.9967)', opacity: '1' },
    ],
    [
      0.05862,
      { transform: 'translate(-0.050cqw,-0.216cqw) rotate(0.008deg) scale(0.9949)', opacity: '1' },
    ],
    [
      0.06057,
      { transform: 'translate(-0.043cqw,-0.054cqw) rotate(0.035deg) scale(0.9931)', opacity: '1' },
    ],
    [
      0.06252,
      { transform: 'translate(-0.029cqw,-0.036cqw) rotate(0.023deg) scale(0.9954)', opacity: '1' },
    ],
    [
      0.06448,
      { transform: 'translate(-0.014cqw,-0.018cqw) rotate(0.012deg) scale(0.9977)', opacity: '1' },
    ],
    [
      0.06643,
      { transform: 'translate(0.000cqw,0.000cqw) rotate(0.000deg) scale(1.0000)', opacity: '1' },
    ],
    [
      0.06839,
      { transform: 'translate(0.014cqw,0.019cqw) rotate(-0.012deg) scale(1.0023)', opacity: '1' },
    ],
    [
      0.07034,
      { transform: 'translate(0.029cqw,0.039cqw) rotate(-0.023deg) scale(1.0046)', opacity: '1' },
    ],
    [
      0.07229,
      { transform: 'translate(0.044cqw,0.059cqw) rotate(-0.035deg) scale(1.0070)', opacity: '1' },
    ],
    [
      0.07425,
      { transform: 'translate(0.076cqw,0.001cqw) rotate(-0.012deg) scale(1.0113)', opacity: '1' },
    ],
    [
      0.07429,
      { transform: 'translate(0.076cqw,0.001cqw) rotate(-0.012deg) scale(1.0113)', opacity: '0' },
    ],
    [
      1,
      { transform: 'translate(0.076cqw,0.001cqw) rotate(-0.012deg) scale(1.0113)', opacity: '0' },
    ],
  ],
  hf38: [
    [0, { opacity: '0' }],
    [0.0742, { opacity: '0' }],
    [0.07425, { opacity: '1' }],
    [0.07834, { opacity: '1' }],
    [0.07839, { opacity: '0' }],
    [1, { opacity: '0' }],
  ],
  hf40: [
    [0, { opacity: '0' }],
    [0.07811, { opacity: '0' }],
    [0.07816, { opacity: '1' }],
    [0.08225, { opacity: '1' }],
    [0.0823, { opacity: '0' }],
    [1, { opacity: '0' }],
  ],
  hf42: [
    [0, { opacity: '0' }],
    [0.08202, { opacity: '0' }],
    [0.08206, { opacity: '1' }],
    [0.08616, { opacity: '1' }],
    [0.08621, { opacity: '0' }],
    [1, { opacity: '0' }],
  ],
  hf44: [
    [0, { opacity: '0' }],
    [0.08592, { opacity: '0' }],
    [0.08597, { opacity: '1' }],
    [0.09007, { opacity: '1' }],
    [0.09011, { opacity: '0' }],
    [1, { opacity: '0' }],
  ],
  hf46: [
    [0, { opacity: '0' }],
    [0.08983, { opacity: '0' }],
    [0.08988, { opacity: '1' }],
    [0.09202, { opacity: '1' }],
    [0.09207, { opacity: '0' }],
    [1, { opacity: '0' }],
  ],
  hf47: [
    [0, { opacity: '0' }],
    [0.09179, { opacity: '0' }],
    [0.09183, { opacity: '1' }],
    [0.09397, { opacity: '1' }],
    [0.09402, { opacity: '0' }],
    [1, { opacity: '0' }],
  ],
  hf48: [
    [0, { opacity: '0' }],
    [0.09374, { opacity: '0' }],
    [0.09379, { opacity: '1' }],
    [0.09593, { opacity: '1' }],
    [0.09597, { opacity: '0' }],
    [1, { opacity: '0' }],
  ],
  hf49: [
    [0, { opacity: '0' }],
    [0.09569, { opacity: '0' }],
    [0.09574, { opacity: '1' }],
    [0.09788, { opacity: '1' }],
    [0.09793, { opacity: '0' }],
    [1, { opacity: '0' }],
  ],
  hf50: [
    [0, { opacity: '0' }],
    [0.09765, { opacity: '0' }],
    [0.09769, { opacity: '1' }],
    [0.09984, { opacity: '1' }],
    [0.09988, { opacity: '0' }],
    [1, { opacity: '0' }],
  ],
  hf51: [
    [0, { opacity: '0' }],
    [0.0996, { opacity: '0' }],
    [0.09965, { opacity: '1' }],
    [0.10179, { opacity: '1' }],
    [0.10184, { opacity: '0' }],
    [1, { opacity: '0' }],
  ],
  hf52: [
    [0, { opacity: '0' }],
    [0.10156, { opacity: '0' }],
    [0.1016, { opacity: '1' }],
    [0.10374, { opacity: '1' }],
    [0.10379, { opacity: '0' }],
    [1, { opacity: '0' }],
  ],
  hf53: [
    [0, { opacity: '0' }],
    [0.10351, { opacity: '0' }],
    [0.10356, { opacity: '1' }],
    [0.1057, { opacity: '1' }],
    [0.10574, { opacity: '0' }],
    [1, { opacity: '0' }],
  ],
  hf54: [
    [0, { opacity: '0' }],
    [0.10546, { opacity: '0' }],
    [0.10551, { opacity: '1' }],
    [0.10765, { opacity: '1' }],
    [0.1077, { opacity: '0' }],
    [1, { opacity: '0' }],
  ],
  s2Vis: [
    [0, { opacity: '0' }],
    [0.13177, { opacity: '0' }, 'cubic-bezier(.5,0,.8,.6)'],
    [0.13974, { opacity: '1' }],
    [0.24197, { opacity: '1' }],
    [0.24244, { opacity: '0' }],
    [1, { opacity: '0' }],
  ],
  s2T: [
    [
      0,
      { transform: 'translate(-1.094cqw,0.625cqw) scale(0.86)', opacity: '0', filter: 'blur(2px)' },
    ],
    [
      0.1313,
      { transform: 'translate(-1.094cqw,0.625cqw) scale(0.86)', opacity: '0', filter: 'blur(2px)' },
    ],
    [
      0.13482,
      {
        transform: 'translate(-1.016cqw,0.547cqw) scale(0.83)',
        opacity: '0.5',
        filter: 'blur(1px)',
      },
    ],
    [
      0.13679,
      {
        transform: 'translate(-1.016cqw,0.547cqw) scale(0.81)',
        opacity: '0.8',
        filter: 'blur(0.5px)',
      },
    ],
    [
      0.14068,
      {
        transform: 'translate(-0.938cqw,0.547cqw) scale(0.775)',
        opacity: '1',
        filter: 'blur(0px)',
      },
    ],
    [
      0.14851,
      { transform: 'translate(-0.781cqw,0.391cqw) scale(0.76)', opacity: '1', filter: 'blur(0px)' },
    ],
    [
      0.1563,
      { transform: 'translate(-0.703cqw,0.312cqw) scale(0.8)', opacity: '1', filter: 'blur(0px)' },
    ],
    [
      0.16413,
      { transform: 'translate(-0.625cqw,0.234cqw) scale(0.83)', opacity: '1', filter: 'blur(0px)' },
    ],
    [
      0.17196,
      {
        transform: 'translate(-0.469cqw,0.234cqw) scale(0.865)',
        opacity: '1',
        filter: 'blur(0px)',
      },
    ],
    [
      0.17974,
      {
        transform: 'translate(-0.391cqw,0.078cqw) scale(0.895)',
        opacity: '1',
        filter: 'blur(0px)',
      },
    ],
    [
      0.18757,
      { transform: 'translate(-0.312cqw,0.078cqw) scale(0.93)', opacity: '1', filter: 'blur(0px)' },
    ],
    [
      0.1954,
      { transform: 'translate(-0.078cqw,0.000cqw) scale(0.97)', opacity: '1', filter: 'blur(0px)' },
    ],
    [
      0.20127,
      { transform: 'translate(0.000cqw,0.000cqw) scale(1)', opacity: '1', filter: 'blur(0px)' },
    ],
    [
      0.20516,
      {
        transform: 'translate(0.156cqw,-0.156cqw) scale(1.029)',
        opacity: '1',
        filter: 'blur(0px)',
      },
    ],
    [
      0.21102,
      {
        transform: 'translate(0.312cqw,-0.234cqw) scale(1.082)',
        opacity: '1',
        filter: 'blur(0px)',
      },
    ],
    [
      0.21688,
      {
        transform: 'translate(0.469cqw,-0.312cqw) scale(1.128)',
        opacity: '1',
        filter: 'blur(0px)',
      },
    ],
    [
      0.22077,
      {
        transform: 'translate(0.703cqw,-0.469cqw) scale(1.203)',
        opacity: '1',
        filter: 'blur(0px)',
      },
    ],
    [
      0.22274,
      {
        transform: 'translate(0.781cqw,-0.547cqw) scale(1.233)',
        opacity: '1',
        filter: 'blur(0.1px)',
      },
    ],
    [
      0.22471,
      {
        transform: 'translate(0.938cqw,-0.625cqw) scale(1.271)',
        opacity: '1',
        filter: 'blur(0.25px)',
      },
    ],
    [
      0.22664,
      {
        transform: 'translate(1.328cqw,-0.781cqw) scale(1.397)',
        opacity: '1',
        filter: 'blur(0.45px)',
      },
    ],
    [
      0.2286,
      {
        transform: 'translate(1.719cqw,-1.016cqw) scale(1.498)',
        opacity: '1',
        filter: 'blur(0.7px)',
      },
    ],
    [
      0.23057,
      {
        transform: 'translate(2.188cqw,-1.328cqw) scale(1.633)',
        opacity: '1',
        filter: 'blur(1.0px)',
      },
    ],
    [
      0.2325,
      {
        transform: 'translate(2.812cqw,-1.719cqw) scale(1.851)',
        opacity: '1',
        filter: 'blur(1.5px)',
      },
    ],
    [
      0.23447,
      { transform: 'translate(3.125cqw,-3.203cqw) scale(2.58)', opacity: '1', filter: 'blur(3px)' },
    ],
    [
      0.23644,
      {
        transform: 'translate(3.281cqw,-5.156cqw) scale(3.78)',
        opacity: '1',
        filter: 'blur(3.8px)',
      },
    ],
    [
      0.23836,
      {
        transform: 'translate(3.516cqw,-8.828cqw) scale(5.8)',
        opacity: '1',
        filter: 'blur(3.6px)',
      },
    ],
    [
      0.24033,
      {
        transform: 'translate(3.750cqw,-13.438cqw) scale(8.5)',
        opacity: '1',
        filter: 'blur(3.2px)',
      },
    ],
    [
      0.24197,
      {
        transform: 'translate(3.906cqw,-16.797cqw) scale(11)',
        opacity: '0.7',
        filter: 'blur(3.2px)',
      },
    ],
    [
      0.24244,
      {
        transform: 'translate(3.906cqw,-17.188cqw) scale(11.5)',
        opacity: '0',
        filter: 'blur(3.2px)',
      },
    ],
    [
      1,
      {
        transform: 'translate(3.906cqw,-17.188cqw) scale(11.5)',
        opacity: '0',
        filter: 'blur(3.2px)',
      },
    ],
  ],
  s2Ghost: [
    [0, { opacity: '0' }],
    [0.22274, { opacity: '0' }],
    [0.2286, { opacity: '1' }],
    [0.24197, { opacity: '1' }],
    [0.24244, { opacity: '0' }],
    [1, { opacity: '0' }],
  ],
  s2Flash: [
    [0, { opacity: '0' }],
    [0.23634, { opacity: '0' }],
    [0.23836, { opacity: '0.08' }],
    [0.24033, { opacity: '0.16' }],
    [0.24197, { opacity: '0.1' }],
    [0.24244, { opacity: '0' }],
    [1, { opacity: '0' }],
  ],
  s3Vis: [
    [0, { opacity: '0' }],
    [0.24197, { opacity: '0' }],
    [0.24244, { opacity: '1' }],
    [0.34232, { opacity: '1' }],
    [0.35404, { opacity: '0' }],
    [1, { opacity: '0' }],
  ],
  s3Tint: [
    [0, { opacity: '0.8' }],
    [0.24244, { opacity: '0.8' }],
    [0.25791, { opacity: '0' }],
    [1, { opacity: '0' }],
  ],
  pTL: [
    [
      0,
      {
        transform: 'translate(0.000%,0.000%) scale(1.0000) rotateY(14deg) rotateZ(0deg)',
        opacity: '1',
        filter: 'blur(0px) brightness(1)',
      },
    ],
    [
      0.24244,
      {
        transform: 'translate(0.000%,0.000%) scale(1.0000) rotateY(14deg) rotateZ(0deg)',
        opacity: '1',
        filter: 'blur(0px) brightness(1)',
      },
    ],
    [
      0.24853,
      {
        transform: 'translate(0.000%,0.000%) scale(1.0000) rotateY(14deg) rotateZ(0deg)',
        opacity: '1',
        filter: 'blur(0px) brightness(1)',
      },
    ],
    [
      0.27198,
      {
        transform: 'translate(-21.429%,-45.330%) scale(1.1429) rotateY(16deg) rotateZ(0deg)',
        opacity: '1',
        filter: 'blur(0px) brightness(1)',
      },
    ],
    [
      0.30012,
      {
        transform: 'translate(-42.857%,-82.418%) scale(1.2857) rotateY(18deg) rotateZ(0deg)',
        opacity: '1',
        filter: 'blur(0.6px) brightness(0.9)',
      },
    ],
    [
      0.31653,
      {
        transform: 'translate(-57.143%,-115.385%) scale(1.3810) rotateY(20deg) rotateZ(0deg)',
        opacity: '1',
        filter: 'blur(1.2px) brightness(0.8)',
      },
    ],
    [
      0.33294,
      {
        transform: 'translate(-83.333%,-123.626%) scale(1.4286) rotateY(22deg) rotateZ(0deg)',
        opacity: '1',
        filter: 'blur(2px) brightness(0.75)',
      },
    ],
    [
      0.34936,
      {
        transform: 'translate(-97.619%,-131.868%) scale(1.4762) rotateY(22deg) rotateZ(0deg)',
        opacity: '1',
        filter: 'blur(2.5px) brightness(0.7)',
      },
    ],
    [
      1,
      {
        transform: 'translate(-97.619%,-131.868%) scale(1.4762) rotateY(22deg) rotateZ(0deg)',
        opacity: '1',
        filter: 'blur(2.5px) brightness(0.7)',
      },
    ],
  ],
  pSQ: [
    [
      0,
      {
        transform: 'translate(0.000%,0.000%) scale(1.0000) rotateY(8deg) rotateZ(0deg)',
        opacity: '1',
        filter: 'blur(0px) brightness(1)',
      },
    ],
    [
      0.24244,
      {
        transform: 'translate(0.000%,0.000%) scale(1.0000) rotateY(8deg) rotateZ(0deg)',
        opacity: '1',
        filter: 'blur(0px) brightness(1)',
      },
    ],
    [
      0.24853,
      {
        transform: 'translate(0.000%,0.000%) scale(1.0000) rotateY(8deg) rotateZ(0deg)',
        opacity: '1',
        filter: 'blur(0px) brightness(1)',
      },
    ],
    [
      0.27198,
      {
        transform: 'translate(-8.333%,-86.538%) scale(1.1667) rotateY(8deg) rotateZ(0deg)',
        opacity: '1',
        filter: 'blur(0px) brightness(1)',
      },
    ],
    [
      0.30012,
      {
        transform: 'translate(-16.667%,-165.865%) scale(1.3333) rotateY(8deg) rotateZ(0deg)',
        opacity: '1',
        filter: 'blur(0.5px) brightness(1)',
      },
    ],
    [
      0.31653,
      {
        transform: 'translate(-33.333%,-288.462%) scale(1.5000) rotateY(8deg) rotateZ(0deg)',
        opacity: '1',
        filter: 'blur(1px) brightness(1)',
      },
    ],
    [
      0.33294,
      {
        transform: 'translate(-50.000%,-389.423%) scale(1.5000) rotateY(8deg) rotateZ(0deg)',
        opacity: '0',
        filter: 'blur(1px) brightness(1)',
      },
    ],
    [
      1,
      {
        transform: 'translate(-50.000%,-389.423%) scale(1.5000) rotateY(8deg) rotateZ(0deg)',
        opacity: '0',
        filter: 'blur(1px) brightness(1)',
      },
    ],
  ],
  pTR: [
    [
      0,
      {
        transform: 'translate(0.000%,0.000%) scale(1.0000) rotateY(-14deg) rotateZ(0deg)',
        opacity: '1',
        filter: 'blur(0px) brightness(1)',
      },
    ],
    [
      0.24244,
      {
        transform: 'translate(0.000%,0.000%) scale(1.0000) rotateY(-14deg) rotateZ(0deg)',
        opacity: '1',
        filter: 'blur(0px) brightness(1)',
      },
    ],
    [
      0.24853,
      {
        transform: 'translate(0.000%,0.000%) scale(1.0000) rotateY(-14deg) rotateZ(0deg)',
        opacity: '1',
        filter: 'blur(0px) brightness(1)',
      },
    ],
    [
      0.27198,
      {
        transform: 'translate(21.875%,-30.469%) scale(1.2500) rotateY(-16deg) rotateZ(0deg)',
        opacity: '1',
        filter: 'blur(0px) brightness(1)',
      },
    ],
    [
      0.30012,
      {
        transform: 'translate(50.000%,-49.219%) scale(1.5000) rotateY(-18deg) rotateZ(0deg)',
        opacity: '1',
        filter: 'blur(0.4px) brightness(1)',
      },
    ],
    [
      0.31653,
      {
        transform: 'translate(75.000%,-63.281%) scale(1.7500) rotateY(-18deg) rotateZ(0deg)',
        opacity: '1',
        filter: 'blur(1px) brightness(0.9)',
      },
    ],
    [
      0.33294,
      {
        transform: 'translate(115.625%,-77.344%) scale(2.1250) rotateY(-20deg) rotateZ(0deg)',
        opacity: '1',
        filter: 'blur(1.6px) brightness(0.85)',
      },
    ],
    [
      0.34936,
      {
        transform: 'translate(131.250%,-86.719%) scale(2.2500) rotateY(-20deg) rotateZ(0deg)',
        opacity: '1',
        filter: 'blur(2.2px) brightness(0.8)',
      },
    ],
    [
      1,
      {
        transform: 'translate(131.250%,-86.719%) scale(2.2500) rotateY(-20deg) rotateZ(0deg)',
        opacity: '1',
        filter: 'blur(2.2px) brightness(0.8)',
      },
    ],
  ],
  pR: [
    [
      0,
      {
        transform: 'translate(0.000%,0.000%) scale(1.0000) rotateY(-18deg) rotateZ(0deg)',
        opacity: '1',
        filter: 'blur(0px) brightness(1)',
      },
    ],
    [
      0.24244,
      {
        transform: 'translate(0.000%,0.000%) scale(1.0000) rotateY(-18deg) rotateZ(0deg)',
        opacity: '1',
        filter: 'blur(0px) brightness(1)',
      },
    ],
    [
      0.24853,
      {
        transform: 'translate(0.000%,0.000%) scale(1.0000) rotateY(-18deg) rotateZ(0deg)',
        opacity: '1',
        filter: 'blur(0px) brightness(1)',
      },
    ],
    [
      0.27198,
      {
        transform: 'translate(34.848%,-2.273%) scale(1.2121) rotateY(-18deg) rotateZ(0deg)',
        opacity: '1',
        filter: 'blur(0px) brightness(1)',
      },
    ],
    [
      0.30012,
      {
        transform: 'translate(74.242%,-4.545%) scale(1.4545) rotateY(-20deg) rotateZ(0deg)',
        opacity: '1',
        filter: 'blur(0.5px) brightness(1)',
      },
    ],
    [
      0.31653,
      {
        transform: 'translate(95.455%,-6.818%) scale(1.5152) rotateY(-22deg) rotateZ(0deg)',
        opacity: '1',
        filter: 'blur(1.2px) brightness(0.85)',
      },
    ],
    [
      0.33294,
      {
        transform: 'translate(110.606%,-9.091%) scale(1.5152) rotateY(-22deg) rotateZ(0deg)',
        opacity: '1',
        filter: 'blur(2px) brightness(0.8)',
      },
    ],
    [
      0.34936,
      {
        transform: 'translate(122.727%,-9.091%) scale(1.5758) rotateY(-24deg) rotateZ(0deg)',
        opacity: '1',
        filter: 'blur(2.5px) brightness(0.75)',
      },
    ],
    [
      1,
      {
        transform: 'translate(122.727%,-9.091%) scale(1.5758) rotateY(-24deg) rotateZ(0deg)',
        opacity: '1',
        filter: 'blur(2.5px) brightness(0.75)',
      },
    ],
  ],
  pL: [
    [
      0,
      {
        transform: 'translate(0.000%,0.000%) scale(1.0000) rotateY(20deg) rotateZ(0deg)',
        opacity: '0.9',
        filter: 'blur(1px) brightness(0.85)',
      },
    ],
    [
      0.24244,
      {
        transform: 'translate(0.000%,0.000%) scale(1.0000) rotateY(20deg) rotateZ(0deg)',
        opacity: '0.9',
        filter: 'blur(1px) brightness(0.85)',
      },
    ],
    [
      0.24853,
      {
        transform: 'translate(0.000%,0.000%) scale(1.0000) rotateY(20deg) rotateZ(0deg)',
        opacity: '0.9',
        filter: 'blur(1px) brightness(0.85)',
      },
    ],
    [
      0.27198,
      {
        transform: 'translate(-16.667%,0.000%) scale(1.1111) rotateY(22deg) rotateZ(0deg)',
        opacity: '0.9',
        filter: 'blur(1.2px) brightness(0.8)',
      },
    ],
    [
      0.30012,
      {
        transform: 'translate(-27.778%,-4.167%) scale(1.2222) rotateY(24deg) rotateZ(0deg)',
        opacity: '0.9',
        filter: 'blur(1.8px) brightness(0.75)',
      },
    ],
    [
      0.31653,
      {
        transform: 'translate(-44.444%,8.333%) scale(1.3333) rotateY(26deg) rotateZ(0deg)',
        opacity: '0.95',
        filter: 'blur(2px) brightness(0.7)',
      },
    ],
    [
      0.33294,
      {
        transform: 'translate(-50.000%,4.167%) scale(1.6667) rotateY(26deg) rotateZ(0deg)',
        opacity: '0.95',
        filter: 'blur(3px) brightness(0.7)',
      },
    ],
    [
      0.34936,
      {
        transform: 'translate(-55.556%,4.167%) scale(1.7778) rotateY(26deg) rotateZ(0deg)',
        opacity: '0.9',
        filter: 'blur(3.5px) brightness(0.65)',
      },
    ],
    [
      1,
      {
        transform: 'translate(-55.556%,4.167%) scale(1.7778) rotateY(26deg) rotateZ(0deg)',
        opacity: '0.9',
        filter: 'blur(3.5px) brightness(0.65)',
      },
    ],
  ],
  pBL: [
    [
      0,
      {
        transform: 'translate(0.000%,0.000%) scale(1.0000) rotateY(16deg) rotateZ(0deg)',
        opacity: '1',
        filter: 'blur(0px) brightness(1)',
      },
    ],
    [
      0.24244,
      {
        transform: 'translate(0.000%,0.000%) scale(1.0000) rotateY(16deg) rotateZ(0deg)',
        opacity: '1',
        filter: 'blur(0px) brightness(1)',
      },
    ],
    [
      0.24853,
      {
        transform: 'translate(0.000%,0.000%) scale(1.0000) rotateY(16deg) rotateZ(0deg)',
        opacity: '1',
        filter: 'blur(0px) brightness(1)',
      },
    ],
    [
      0.27198,
      {
        transform: 'translate(-16.071%,32.143%) scale(1.1071) rotateY(18deg) rotateZ(0deg)',
        opacity: '1',
        filter: 'blur(0px) brightness(1)',
      },
    ],
    [
      0.30012,
      {
        transform: 'translate(-35.714%,48.214%) scale(1.2857) rotateY(20deg) rotateZ(0deg)',
        opacity: '1',
        filter: 'blur(0.5px) brightness(0.95)',
      },
    ],
    [
      0.31653,
      {
        transform: 'translate(-50.000%,66.964%) scale(1.4286) rotateY(20deg) rotateZ(0deg)',
        opacity: '1',
        filter: 'blur(1.2px) brightness(0.85)',
      },
    ],
    [
      0.33294,
      {
        transform: 'translate(-78.571%,83.036%) scale(1.5714) rotateY(22deg) rotateZ(0deg)',
        opacity: '1',
        filter: 'blur(2.2px) brightness(0.8)',
      },
    ],
    [
      0.34936,
      {
        transform: 'translate(-92.857%,93.750%) scale(1.6429) rotateY(22deg) rotateZ(0deg)',
        opacity: '1',
        filter: 'blur(2.8px) brightness(0.75)',
      },
    ],
    [
      1,
      {
        transform: 'translate(-92.857%,93.750%) scale(1.6429) rotateY(22deg) rotateZ(0deg)',
        opacity: '1',
        filter: 'blur(2.8px) brightness(0.75)',
      },
    ],
  ],
  pBR: [
    [
      0,
      {
        transform: 'translate(0.000%,0.000%) scale(1.0000) rotateY(-12deg) rotateZ(0deg)',
        opacity: '1',
        filter: 'blur(0px) brightness(1)',
      },
    ],
    [
      0.24244,
      {
        transform: 'translate(0.000%,0.000%) scale(1.0000) rotateY(-12deg) rotateZ(0deg)',
        opacity: '1',
        filter: 'blur(0px) brightness(1)',
      },
    ],
    [
      0.24853,
      {
        transform: 'translate(0.000%,0.000%) scale(1.0000) rotateY(-12deg) rotateZ(0deg)',
        opacity: '1',
        filter: 'blur(0px) brightness(1)',
      },
    ],
    [
      0.27198,
      {
        transform: 'translate(16.071%,26.786%) scale(1.1786) rotateY(-14deg) rotateZ(0deg)',
        opacity: '1',
        filter: 'blur(0px) brightness(1)',
      },
    ],
    [
      0.30012,
      {
        transform: 'translate(39.286%,45.536%) scale(1.4286) rotateY(-16deg) rotateZ(0deg)',
        opacity: '1',
        filter: 'blur(0.4px) brightness(0.95)',
      },
    ],
    [
      0.31653,
      {
        transform: 'translate(55.357%,61.607%) scale(1.5357) rotateY(-16deg) rotateZ(0deg)',
        opacity: '1',
        filter: 'blur(1px) brightness(0.85)',
      },
    ],
    [
      0.33294,
      {
        transform: 'translate(78.571%,77.679%) scale(1.7857) rotateY(-18deg) rotateZ(0deg)',
        opacity: '1',
        filter: 'blur(1.8px) brightness(0.8)',
      },
    ],
    [
      0.34936,
      {
        transform: 'translate(89.286%,88.393%) scale(1.8571) rotateY(-18deg) rotateZ(0deg)',
        opacity: '1',
        filter: 'blur(2.4px) brightness(0.75)',
      },
    ],
    [
      1,
      {
        transform: 'translate(89.286%,88.393%) scale(1.8571) rotateY(-18deg) rotateZ(0deg)',
        opacity: '1',
        filter: 'blur(2.4px) brightness(0.75)',
      },
    ],
  ],
  pML: [
    [
      0,
      {
        transform: 'translate(0.000%,0.000%) scale(1.0000) rotateY(10deg) rotateZ(0deg)',
        opacity: '0',
        filter: 'blur(0px) brightness(1)',
      },
    ],
    [
      0.24244,
      {
        transform: 'translate(0.000%,0.000%) scale(1.0000) rotateY(10deg) rotateZ(0deg)',
        opacity: '0',
        filter: 'blur(0px) brightness(1)',
      },
    ],
    [
      0.30012,
      {
        transform: 'translate(-25.000%,-18.750%) scale(1.1250) rotateY(10deg) rotateZ(0deg)',
        opacity: '0',
        filter: 'blur(0px) brightness(1)',
      },
    ],
    [
      0.30715,
      {
        transform: 'translate(-31.250%,-28.125%) scale(1.1875) rotateY(10deg) rotateZ(0deg)',
        opacity: '1',
        filter: 'blur(0.8px) brightness(0.8)',
      },
    ],
    [
      0.31653,
      {
        transform: 'translate(-37.500%,-37.500%) scale(1.2500) rotateY(10deg) rotateZ(0deg)',
        opacity: '1',
        filter: 'blur(1px) brightness(0.8)',
      },
    ],
    [
      0.33294,
      {
        transform: 'translate(-40.625%,-51.562%) scale(1.3125) rotateY(12deg) rotateZ(0deg)',
        opacity: '1',
        filter: 'blur(1.6px) brightness(0.75)',
      },
    ],
    [
      0.34936,
      {
        transform: 'translate(-50.000%,-60.938%) scale(1.3750) rotateY(12deg) rotateZ(0deg)',
        opacity: '1',
        filter: 'blur(2px) brightness(0.7)',
      },
    ],
    [
      1,
      {
        transform: 'translate(-50.000%,-60.938%) scale(1.3750) rotateY(12deg) rotateZ(0deg)',
        opacity: '1',
        filter: 'blur(2px) brightness(0.7)',
      },
    ],
  ],
  pMR: [
    [
      0,
      {
        transform: 'translate(0.000%,0.000%) scale(1.0000) rotateY(-10deg) rotateZ(0deg)',
        opacity: '0',
        filter: 'blur(0px) brightness(1)',
      },
    ],
    [
      0.24244,
      {
        transform: 'translate(0.000%,0.000%) scale(1.0000) rotateY(-10deg) rotateZ(0deg)',
        opacity: '0',
        filter: 'blur(0px) brightness(1)',
      },
    ],
    [
      0.30012,
      {
        transform: 'translate(20.000%,-3.750%) scale(1.1000) rotateY(-10deg) rotateZ(0deg)',
        opacity: '0',
        filter: 'blur(0px) brightness(1)',
      },
    ],
    [
      0.30715,
      {
        transform: 'translate(30.000%,-3.750%) scale(1.2000) rotateY(-10deg) rotateZ(0deg)',
        opacity: '1',
        filter: 'blur(0.8px) brightness(0.85)',
      },
    ],
    [
      0.31653,
      {
        transform: 'translate(47.500%,-3.750%) scale(1.2500) rotateY(-12deg) rotateZ(0deg)',
        opacity: '1',
        filter: 'blur(1px) brightness(0.85)',
      },
    ],
    [
      0.33294,
      {
        transform: 'translate(97.500%,22.500%) scale(1.8500) rotateY(-14deg) rotateZ(0deg)',
        opacity: '1',
        filter: 'blur(2px) brightness(0.8)',
      },
    ],
    [
      0.34936,
      {
        transform: 'translate(120.000%,30.000%) scale(2.0000) rotateY(-14deg) rotateZ(0deg)',
        opacity: '1',
        filter: 'blur(2.6px) brightness(0.75)',
      },
    ],
    [
      1,
      {
        transform: 'translate(120.000%,30.000%) scale(2.0000) rotateY(-14deg) rotateZ(0deg)',
        opacity: '1',
        filter: 'blur(2.6px) brightness(0.75)',
      },
    ],
  ],
  pSM: [
    [
      0,
      {
        transform: 'translate(0.000%,0.000%) scale(1.0000) rotateY(10deg) rotateZ(0deg)',
        opacity: '0',
        filter: 'blur(0px) brightness(1)',
      },
    ],
    [
      0.24244,
      {
        transform: 'translate(0.000%,0.000%) scale(1.0000) rotateY(10deg) rotateZ(0deg)',
        opacity: '0',
        filter: 'blur(0px) brightness(1)',
      },
    ],
    [
      0.29543,
      {
        transform: 'translate(-50.000%,32.452%) scale(1.1250) rotateY(10deg) rotateZ(0deg)',
        opacity: '0',
        filter: 'blur(0px) brightness(1)',
      },
    ],
    [
      0.30012,
      {
        transform: 'translate(-50.000%,32.452%) scale(1.1250) rotateY(10deg) rotateZ(0deg)',
        opacity: '1',
        filter: 'blur(0.8px) brightness(0.8)',
      },
    ],
    [
      0.31653,
      {
        transform: 'translate(-37.500%,64.904%) scale(1.5000) rotateY(10deg) rotateZ(0deg)',
        opacity: '1',
        filter: 'blur(1.2px) brightness(0.8)',
      },
    ],
    [
      0.33294,
      {
        transform: 'translate(-62.500%,97.356%) scale(1.7500) rotateY(10deg) rotateZ(0deg)',
        opacity: '1',
        filter: 'blur(1.8px) brightness(0.75)',
      },
    ],
    [
      0.34936,
      {
        transform: 'translate(-75.000%,118.990%) scale(1.8750) rotateY(10deg) rotateZ(0deg)',
        opacity: '1',
        filter: 'blur(2.4px) brightness(0.7)',
      },
    ],
    [
      1,
      {
        transform: 'translate(-75.000%,118.990%) scale(1.8750) rotateY(10deg) rotateZ(0deg)',
        opacity: '1',
        filter: 'blur(2.4px) brightness(0.7)',
      },
    ],
  ],
  pC: [
    [
      0,
      {
        transform: 'translate(0.000%,0.000%) scale(1.0000) rotateY(-8deg) rotateZ(0deg)',
        opacity: '1',
        filter: 'blur(0px) brightness(1)',
      },
    ],
    [
      0.24244,
      {
        transform: 'translate(0.000%,0.000%) scale(1.0000) rotateY(-8deg) rotateZ(0deg)',
        opacity: '1',
        filter: 'blur(0px) brightness(1)',
      },
    ],
    [
      0.24853,
      {
        transform: 'translate(0.000%,0.000%) scale(1.0000) rotateY(-8deg) rotateZ(0deg)',
        opacity: '1',
        filter: 'blur(0px) brightness(1)',
      },
    ],
    [
      0.27198,
      {
        transform: 'translate(0.934%,0.000%) scale(1.2500) rotateY(-30deg) rotateZ(0deg)',
        opacity: '1',
        filter: 'blur(0px) brightness(1)',
      },
    ],
    [
      0.30012,
      {
        transform: 'translate(6.540%,3.123%) scale(1.5624) rotateY(-42deg) rotateZ(0deg)',
        opacity: '1',
        filter: 'blur(0px) brightness(1)',
      },
    ],
    [
      0.30574,
      {
        transform: 'translate(6.540%,3.123%) scale(1.6069) rotateY(-64deg) rotateZ(0deg)',
        opacity: '1',
        filter: 'blur(0.4px) brightness(1)',
      },
    ],
    [
      0.3095,
      {
        transform: 'translate(4.671%,3.123%) scale(1.6256) rotateY(-88deg) rotateZ(0deg)',
        opacity: '1',
        filter: 'blur(0.8px) brightness(1)',
      },
    ],
    [
      0.31043,
      {
        transform: 'translate(4.671%,3.123%) scale(1.6256) rotateY(-90deg) rotateZ(0deg)',
        opacity: '0',
        filter: 'blur(0.8px) brightness(1)',
      },
    ],
    [
      1,
      {
        transform: 'translate(4.671%,3.123%) scale(1.6256) rotateY(-90deg) rotateZ(0deg)',
        opacity: '0',
        filter: 'blur(0.8px) brightness(1)',
      },
    ],
  ],
  pPH: [
    [
      0,
      {
        transform: 'translate(0.000%,0.000%) scale(1.0000) rotateY(90deg) rotateZ(0deg)',
        visibility: 'hidden',
      },
    ],
    [
      0.24244,
      {
        transform: 'translate(0.000%,0.000%) scale(1.0000) rotateY(90deg) rotateZ(0deg)',
        visibility: 'hidden',
      },
    ],
    [
      0.3095,
      {
        transform: 'translate(0.000%,0.000%) scale(1.0000) rotateY(92deg) rotateZ(0deg)',
        visibility: 'hidden',
      },
    ],
    [
      0.31043,
      {
        transform: 'translate(4.375%,-0.823%) scale(1.0938) rotateY(90deg) rotateZ(0deg)',
        visibility: 'visible',
      },
    ],
    [
      0.31653,
      {
        transform: 'translate(4.375%,-0.823%) scale(1.0938) rotateY(82deg) rotateZ(2deg)',
        visibility: 'visible',
      },
    ],
    [
      0.32356,
      {
        transform: 'translate(1.250%,0.000%) scale(1.0375) rotateY(38deg) rotateZ(4deg)',
        visibility: 'visible',
      },
    ],
    [
      0.33294,
      {
        transform: 'translate(0.000%,0.823%) scale(1.0000) rotateY(-6deg) rotateZ(5deg)',
        visibility: 'visible',
      },
    ],
    [
      0.34936,
      {
        transform: 'translate(0.000%,0.823%) scale(1.0125) rotateY(-10deg) rotateZ(5deg)',
        visibility: 'visible',
      },
    ],
    [
      1,
      {
        transform: 'translate(0.000%,0.823%) scale(1.0125) rotateY(-10deg) rotateZ(5deg)',
        visibility: 'visible',
      },
    ],
  ],
  webTxt: [
    [0, { transform: 'translate(0,0) scale(.89)', opacity: '1' }],
    [0.24244, { transform: 'translate(0,0) scale(.89)', opacity: '1' }],
    [0.24853, { transform: 'translate(0,0) scale(.89)', opacity: '1' }],
    [0.27198, { transform: 'translate(-1%,-60%) scale(1)', opacity: '1' }],
    [0.30012, { transform: 'translate(1%,-160%) scale(1.04)', opacity: '1' }],
    [0.30481, { transform: 'translate(2%,-175%) scale(1.05)', opacity: '.5' }],
    [0.30856, { transform: 'translate(2%,-185%) scale(1.05)', opacity: '0' }],
    [1, { transform: 'translate(2%,-185%) scale(1.05)', opacity: '0' }],
  ],
  appTxt: [
    [0, { transform: 'scale(.9)', opacity: '0' }],
    [0.32169, { transform: 'scale(.9)', opacity: '0' }],
    [0.32825, { transform: 'scale(1)', opacity: '1' }],
    [0.34936, { transform: 'scale(1.03) translate(0,-3%)', opacity: '1' }],
    [1, { transform: 'scale(1.03) translate(0,-3%)', opacity: '1' }],
  ],
  s4Vis: [
    [0, { opacity: '0' }],
    [0.34138, { opacity: '0' }],
    [0.35264, { opacity: '1' }],
    [0.38968, { opacity: '1' }],
    [0.39109, { opacity: '0' }],
    [1, { opacity: '0' }],
  ],
  s4Cam: [
    [0, { transform: 'translate(0,0) scale(1.02)', filter: 'blur(0px)' }],
    [0.34138, { transform: 'translate(0,0) scale(1.02)', filter: 'blur(0px)' }],
    [0.38312, { transform: 'translate(0,0) scale(1.035)', filter: 'blur(0px)' }],
    [0.38687, { transform: 'translate(11%,4.5%) scale(.88)', filter: 'blur(2.5px)' }],
    [0.39062, { transform: 'translate(26%,9%) scale(.78)', filter: 'blur(6px)' }],
    [1, { transform: 'translate(26%,9%) scale(.78)', filter: 'blur(6px)' }],
  ],
  s5Vis: [
    [0, { opacity: '0' }],
    [0.39062, { opacity: '0' }],
    [0.39109, { opacity: '1' }],
    [0.483, { opacity: '1' }],
    [0.49801, { opacity: '0' }],
    [1, { opacity: '0' }],
  ],
  oTL: [
    [0, { transform: 'translate(0.000%,0.000%) scale(1.0000) rotate(0deg)', opacity: '1' }],
    [0.39109, { transform: 'translate(0.000%,0.000%) scale(1.0000) rotate(0deg)', opacity: '1' }],
    [0.40328, { transform: 'translate(-1.786%,-1.572%) scale(1.0000) rotate(0deg)', opacity: '1' }],
    [0.43611, { transform: 'translate(-0.893%,-1.572%) scale(0.9821) rotate(0deg)', opacity: '1' }],
    [
      0.46424,
      { transform: 'translate(-39.286%,-20.439%) scale(0.8929) rotate(-12deg)', opacity: '1' },
    ],
    [
      0.47831,
      { transform: 'translate(-69.643%,-11.005%) scale(0.7857) rotate(-18deg)', opacity: '0.5' },
    ],
    [
      0.48769,
      { transform: 'translate(-82.143%,-7.861%) scale(0.7500) rotate(-20deg)', opacity: '0' },
    ],
    [1, { transform: 'translate(-82.143%,-7.861%) scale(0.7500) rotate(-20deg)', opacity: '0' }],
  ],
  oSC: [
    [0, { transform: 'translate(0.000%,0.000%) scale(1.0000) rotate(0deg)', opacity: '1' }],
    [0.39109, { transform: 'translate(0.000%,0.000%) scale(1.0000) rotate(0deg)', opacity: '1' }],
    [0.40328, { transform: 'translate(0.000%,0.597%) scale(1.0000) rotate(0deg)', opacity: '1' }],
    [0.43611, { transform: 'translate(-1.136%,2.983%) scale(1.0227) rotate(0deg)', opacity: '1' }],
    [0.46424, { transform: 'translate(40.909%,-0.597%) scale(1.0000) rotate(0deg)', opacity: '1' }],
    [
      0.47831,
      { transform: 'translate(52.273%,12.528%) scale(1.0909) rotate(0deg)', opacity: '0.85' },
    ],
    [
      0.49004,
      { transform: 'translate(43.182%,34.006%) scale(0.7273) rotate(0deg)', opacity: '0.25' },
    ],
    [0.49707, { transform: 'translate(43.182%,38.778%) scale(0.6364) rotate(0deg)', opacity: '0' }],
    [1, { transform: 'translate(43.182%,38.778%) scale(0.6364) rotate(0deg)', opacity: '0' }],
  ],
  oTR: [
    [0, { transform: 'translate(0.000%,0.000%) scale(1.0000) rotate(0deg)', opacity: '1' }],
    [0.39109, { transform: 'translate(0.000%,0.000%) scale(1.0000) rotate(0deg)', opacity: '1' }],
    [0.40328, { transform: 'translate(-2.500%,0.000%) scale(1.0000) rotate(0deg)', opacity: '1' }],
    [0.43611, { transform: 'translate(-7.500%,7.312%) scale(1.0000) rotate(0deg)', opacity: '1' }],
    [0.46424, { transform: 'translate(27.500%,32.384%) scale(1.0000) rotate(4deg)', opacity: '1' }],
    [
      0.47831,
      { transform: 'translate(47.500%,78.348%) scale(0.9000) rotate(6deg)', opacity: '0.7' },
    ],
    [0.48769, { transform: 'translate(55.000%,90.884%) scale(0.8500) rotate(7deg)', opacity: '0' }],
    [1, { transform: 'translate(55.000%,90.884%) scale(0.8500) rotate(7deg)', opacity: '0' }],
  ],
  oBR: [
    [0, { transform: 'translate(0.000%,0.000%) scale(1.0000) rotate(-1deg)', opacity: '1' }],
    [0.39109, { transform: 'translate(0.000%,0.000%) scale(1.0000) rotate(-1deg)', opacity: '1' }],
    [0.40328, { transform: 'translate(0.000%,0.000%) scale(1.0000) rotate(-1deg)', opacity: '1' }],
    [0.43611, { transform: 'translate(2.083%,1.089%) scale(0.9861) rotate(-1deg)', opacity: '1' }],
    [
      0.46424,
      { transform: 'translate(4.167%,-14.157%) scale(1.0278) rotate(-5deg)', opacity: '1' },
    ],
    [
      0.47362,
      { transform: 'translate(8.333%,-17.424%) scale(1.0556) rotate(-6deg)', opacity: '0.4' },
    ],
    [
      0.48066,
      { transform: 'translate(11.111%,-21.780%) scale(1.0556) rotate(-7deg)', opacity: '0' },
    ],
    [1, { transform: 'translate(11.111%,-21.780%) scale(1.0556) rotate(-7deg)', opacity: '0' }],
  ],
  oGL: [
    [0, { transform: 'translate(0.000%,0.000%) scale(1.0000) rotate(0deg)', opacity: '1' }],
    [0.39109, { transform: 'translate(0.000%,0.000%) scale(1.0000) rotate(0deg)', opacity: '1' }],
    [0.40328, { transform: 'translate(0.000%,0.000%) scale(1.0000) rotate(0deg)', opacity: '1' }],
    [0.43611, { transform: 'translate(-9.091%,5.114%) scale(1.0182) rotate(0deg)', opacity: '1' }],
    [
      0.46424,
      { transform: 'translate(-36.364%,66.477%) scale(1.1818) rotate(0deg)', opacity: '1' },
    ],
    [
      0.47831,
      { transform: 'translate(-63.636%,56.250%) scale(1.1818) rotate(0deg)', opacity: '1' },
    ],
    [
      0.49004,
      { transform: 'translate(-118.182%,-66.477%) scale(0.7273) rotate(0deg)', opacity: '0.45' },
    ],
    [
      0.49707,
      { transform: 'translate(-131.818%,-74.148%) scale(0.6364) rotate(0deg)', opacity: '0' },
    ],
    [1, { transform: 'translate(-131.818%,-74.148%) scale(0.6364) rotate(0deg)', opacity: '0' }],
  ],
  oBX: [
    [0, { transform: 'translate(0.000%,0.000%) scale(1.0000) rotate(0deg)', opacity: '1' }],
    [0.39109, { transform: 'translate(0.000%,0.000%) scale(1.0000) rotate(0deg)', opacity: '1' }],
    [0.40328, { transform: 'translate(0.000%,0.000%) scale(1.0000) rotate(0deg)', opacity: '1' }],
    [
      0.43611,
      { transform: 'translate(-10.714%,-8.345%) scale(1.0000) rotate(0deg)', opacity: '1' },
    ],
    [
      0.46424,
      { transform: 'translate(-19.643%,-105.701%) scale(0.8929) rotate(-6deg)', opacity: '0.85' },
    ],
    [
      0.47831,
      { transform: 'translate(-71.429%,-125.172%) scale(0.7143) rotate(-10deg)', opacity: '0.3' },
    ],
    [
      0.48769,
      { transform: 'translate(-85.714%,-130.735%) scale(0.7143) rotate(-12deg)', opacity: '0' },
    ],
    [1, { transform: 'translate(-85.714%,-130.735%) scale(0.7143) rotate(-12deg)', opacity: '0' }],
  ],
  softTxt: [
    [0, { opacity: '0' }],
    [0.39062, { opacity: '0' }],
    [0.39484, { opacity: '1' }],
    [0.44783, { opacity: '1' }],
    [0.45721, { opacity: '0' }],
    [1, { opacity: '0' }],
  ],
  orbitMove: [
    [0, { transform: 'translate(0,0) scale(1,1) rotate(-3deg)', opacity: '1' }],
    [0.39109, { transform: 'translate(0,0) scale(1,1) rotate(-3deg)', opacity: '1' }],
    [0.43611, { transform: 'translate(0,0) scale(1,1) rotate(-3deg)', opacity: '1' }],
    [0.46424, { transform: 'translate(13.5%,2%) scale(.78,1.02) rotate(-12deg)', opacity: '1' }],
    [0.47456, { transform: 'translate(18%,6%) scale(.8,1.08) rotate(-16deg)', opacity: '1' }],
    [0.47925, { transform: 'translate(20%,8%) scale(.81,1.1) rotate(-18deg)', opacity: '.45' }],
    [0.48488, { transform: 'translate(22%,10%) scale(.83,1.12) rotate(-20deg)', opacity: '0' }],
    [1, { transform: 'translate(22%,10%) scale(.83,1.12) rotate(-20deg)', opacity: '0' }],
  ],
  orbitDraw: [
    [0, { strokeDashoffset: '1000' }],
    [0.39203, { strokeDashoffset: '1000' }],
    [0.43517, { strokeDashoffset: '0' }, 'cubic-bezier(.3,.1,.4,1)'],
    [1, { strokeDashoffset: '0' }],
  ],
  s6Vis: [
    [0, { opacity: '0' }],
    [0.46049, { opacity: '0' }],
    [0.46659, { opacity: '1' }],
    [0.60023, { opacity: '1' }],
    [0.60258, { opacity: '0' }],
    [1, { opacity: '0' }],
  ],
  s6wVis: [
    [0, { opacity: '0', filter: 'blur(0px)' }],
    [0.46049, { opacity: '0', filter: 'blur(0px)' }],
    [0.46659, { opacity: '1', filter: 'blur(0px)' }],
    [0.58617, { opacity: '1', filter: 'blur(0px)' }],
    [0.59179, { opacity: '.62', filter: 'blur(.4px)' }],
    [0.59555, { opacity: '.35', filter: 'blur(1px)' }],
    [0.60023, { opacity: '0', filter: 'blur(2px)' }],
    [1, { opacity: '0', filter: 'blur(2px)' }],
  ],
  s6Bg: [
    [0, { opacity: '0' }],
    [0.47456, { opacity: '0' }],
    [0.49472, { opacity: '1' }],
    [1, { opacity: '1' }],
  ],
  w1In: [
    [0, { opacity: '0' }],
    [0.46049, { opacity: '0' }],
    [0.46893, { opacity: '1' }],
    [1, { opacity: '1' }],
  ],
  w23In: [
    [0, { opacity: '0' }],
    [0.47925, { opacity: '0' }],
    [0.49238, { opacity: '1' }],
    [1, { opacity: '1' }],
  ],
  L0: [
    [0, { opacity: '0' }],
    [0.468, { opacity: '0' }],
    [0.47362, { opacity: '1' }],
    [0.50457, { opacity: '1' }],
    [0.50926, { opacity: '0' }],
    [1, { opacity: '0' }],
  ],
  L1: [
    [0, { opacity: '0' }],
    [0.46964, { opacity: '0' }],
    [0.47526, { opacity: '1' }],
    [0.50598, { opacity: '1' }],
    [0.51067, { opacity: '0' }],
    [1, { opacity: '0' }],
  ],
  L2: [
    [0, { opacity: '0' }],
    [0.47128, { opacity: '0' }],
    [0.47691, { opacity: '1' }],
    [0.50739, { opacity: '1' }],
    [0.51208, { opacity: '0' }],
    [1, { opacity: '0' }],
  ],
  L3: [
    [0, { opacity: '0' }],
    [0.47292, { opacity: '0' }],
    [0.47855, { opacity: '1' }],
    [0.50879, { opacity: '1' }],
    [0.51348, { opacity: '0' }],
    [1, { opacity: '0' }],
  ],
  L4: [
    [0, { opacity: '0' }],
    [0.47456, { opacity: '0' }],
    [0.48019, { opacity: '1' }],
    [0.5102, { opacity: '1' }],
    [0.51489, { opacity: '0' }],
    [1, { opacity: '0' }],
  ],
  L5: [
    [0, { opacity: '0' }],
    [0.4762, { opacity: '0' }],
    [0.48183, { opacity: '1' }],
    [0.51161, { opacity: '1' }],
    [0.5163, { opacity: '0' }],
    [1, { opacity: '0' }],
  ],
  L6: [
    [0, { opacity: '0' }],
    [0.50926, { opacity: '0' }],
    [0.51301, { opacity: '1' }],
    [0.53036, { opacity: '1' }],
    [0.53505, { opacity: '0' }],
    [1, { opacity: '0' }],
  ],
  L7: [
    [0, { opacity: '0' }],
    [0.51278, { opacity: '0' }],
    [0.51653, { opacity: '1' }],
    [0.53388, { opacity: '1' }],
    [0.53857, { opacity: '0' }],
    [1, { opacity: '0' }],
  ],
  L8: [
    [0, { opacity: '0' }],
    [0.5163, { opacity: '0' }],
    [0.52005, { opacity: '1' }],
    [0.5374, { opacity: '1' }],
    [0.54209, { opacity: '0' }],
    [1, { opacity: '0' }],
  ],
  L9: [
    [0, { opacity: '0' }],
    [0.51981, { opacity: '0' }],
    [0.52356, { opacity: '1' }],
    [0.54021, { opacity: '1' }],
    [0.5449, { opacity: '0' }],
    [1, { opacity: '0' }],
  ],
  L10: [
    [0, { opacity: '0' }],
    [0.52333, { opacity: '0' }],
    [0.52708, { opacity: '1' }],
    [0.54021, { opacity: '1' }],
    [0.5449, { opacity: '0' }],
    [1, { opacity: '0' }],
  ],
  L11: [
    [0, { opacity: '0' }],
    [0.52685, { opacity: '0' }],
    [0.5306, { opacity: '1' }],
    [0.54021, { opacity: '1' }],
    [0.5449, { opacity: '0' }],
    [1, { opacity: '0' }],
  ],
  L12: [
    [0, { opacity: '0' }],
    [0.53036, { opacity: '0' }],
    [0.53411, { opacity: '1' }],
    [0.54209, { opacity: '1' }],
    [0.54678, { opacity: '0' }],
    [1, { opacity: '0' }],
  ],
  L13: [
    [0, { opacity: '0' }],
    [0.54115, { opacity: '0' }],
    [0.54349, { opacity: '.5' }],
    [0.54537, { opacity: '1' }],
    [1, { opacity: '1' }],
  ],
  L14: [
    [0, { opacity: '0' }],
    [0.54443, { opacity: '0' }],
    [0.54678, { opacity: '.5' }],
    [0.54865, { opacity: '1' }],
    [1, { opacity: '1' }],
  ],
  L15: [
    [0, { opacity: '0' }],
    [0.54865, { opacity: '0' }],
    [0.551, { opacity: '.5' }],
    [0.55287, { opacity: '1' }],
    [1, { opacity: '1' }],
  ],
  L16: [
    [0, { opacity: '0' }],
    [0.5524, { opacity: '0' }],
    [0.55475, { opacity: '.5' }],
    [0.55662, { opacity: '1' }],
    [1, { opacity: '1' }],
  ],
  s7Vis: [
    [0, { opacity: '0' }],
    [0.57819, { opacity: '0' }],
    [0.58242, { opacity: '0.05' }],
    [0.58617, { opacity: '0.3' }],
    [0.59179, { opacity: '0.65' }],
    [0.59555, { opacity: '0.85' }],
    [0.60023, { opacity: '1' }],
    [1, { opacity: '1' }],
  ],
  washOp: [
    [0, { opacity: '0' }],
    [0.57819, { opacity: '0' }],
    [0.58242, { opacity: '0.26' }],
    [0.58617, { opacity: '0.31' }],
    [0.59179, { opacity: '0.32' }],
    [0.59555, { opacity: '0.17' }],
    [0.60023, { opacity: '0' }],
    [1, { opacity: '0' }],
  ],
  s7Logo: [
    [0, { opacity: '0', filter: 'blur(5px)' }],
    [0.59179, { opacity: '0', filter: 'blur(5px)' }],
    [0.60961, { opacity: '1', filter: 'blur(0px)' }],
    [1, { opacity: '1', filter: 'blur(0px)' }],
  ],
  s7Tag: [
    [0, { opacity: '0' }],
    [0.62134, { opacity: '0' }],
    [0.63869, { opacity: '1' }],
    [1, { opacity: '1' }],
  ],
  gFade: [
    [0, { opacity: '0' }],
    [0.01407, { opacity: '1' }],
    [0.9789, { opacity: '1' }],
    [1, { opacity: '0' }],
  ],
};
