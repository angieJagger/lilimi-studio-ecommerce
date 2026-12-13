import { Component, inject } from '@angular/core';
import { RouterOutlet } from '@angular/router';
import { Header } from '../header/header';
import { Footer } from '../footer/footer';
import { PrimaryButtonEffect } from '../../shared/effects/primary-button-effect';
import { TranslocoPipe } from '@jsverse/transloco';
import { ShopModeService } from '../../core/shop/shop-mode.service';

@Component({
  imports: [RouterOutlet, Header, Footer, TranslocoPipe],
  selector: 'app-shop-layout',
  styleUrl: './shop-layout.scss',
  templateUrl: './shop-layout.html',
})
export class ShopLayout {
  protected readonly shopMode = inject(ShopModeService);

  constructor() {
    inject(PrimaryButtonEffect);
  }
}
