import { Component, effect, inject, signal } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { Workspace } from './workspace';
import { Summary } from '../../core/api/models';
import { errorMessage } from '../../core/api/errors';
import { UI } from '../../shared/ui';
import { ErrorBanner } from '../../shared/feedback';
@Component({
  selector: 'app-overview',
  imports: [...UI, ErrorBanner],
  templateUrl: './overview.html',
})
export class Overview {
  readonly ws = inject(Workspace);
  readonly summary = signal<Summary | null>(null);
  readonly loading = signal(true);
  readonly error = signal('');
  constructor() {
    effect(() => {
      this.ws.revision();
      void this.load();
    });
  }
  get ratio() {
    const s = this.summary();
    return s?.totalTasks ? Math.round((s.completedTasks / s.totalTasks) * 100) : 0;
  }
  async load() {
    this.loading.set(true);
    this.error.set('');
    try {
      this.summary.set(await firstValueFrom(this.ws.api.summary(this.ws.id)));
    } catch (error) {
      this.summary.set(null);
      this.error.set(errorMessage(error));
    } finally {
      this.loading.set(false);
    }
  }
}
