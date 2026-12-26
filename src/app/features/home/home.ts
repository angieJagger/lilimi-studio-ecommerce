import { Component, computed, inject } from '@angular/core';
import { RouterLink } from '@angular/router';
import { toSignal } from '@angular/core/rxjs-interop';
import { TranslocoPipe, TranslocoService } from '@jsverse/transloco';
import { ProductCard } from '../../shared/components/product-card/product-card';
import { additionalStudioServices, type primaryStudioServices } from '../../shared/studio-services';
import { ProductCatalogService } from '../products/product-catalog.service';
import { HomeHero } from './home-hero/home-hero';

@Component({
  imports: [TranslocoPipe, RouterLink, ProductCard, HomeHero],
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
    { id: 'automation', section: 'automation' },
    { id: 'maintenance', section: 'maintenance' },
  ] as const satisfies readonly {
    id: string;
    section: (typeof primaryStudioServices)[number]['id'];
  }[];

  // Translation keys of the status rows shown in the decorative card previews.
  protected readonly previewSteps = {
    automation: ['orderAccepted', 'filesSent', 'notificationDelivered'],
    maintenance: ['updateInstalled', 'backupCompleted', 'fixDeployed'],
  } as const;

  constructor() {
    // Refresh an earlier catalog snapshot when returning after product edits.
    if (this.catalog.state().status !== 'loading') {
      this.catalog.reload();
    }
  }
}
