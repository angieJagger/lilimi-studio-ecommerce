import { Component, inject } from '@angular/core';
import { RouterLink } from '@angular/router';
import { TranslocoPipe, TranslocoService } from '@jsverse/transloco';
import { HeroAnimation } from './hero-animation/hero-animation';

@Component({
  imports: [TranslocoPipe, RouterLink, HeroAnimation],
  selector: 'app-home-hero',
  styleUrl: './home-hero.scss',
  templateUrl: './home-hero.html',
})
export class HomeHero {
  protected readonly transloco = inject(TranslocoService);
}
