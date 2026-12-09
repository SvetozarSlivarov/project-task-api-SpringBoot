import { Component, inject, signal } from '@angular/core';
import { ActivatedRoute, Router } from '@angular/router';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { catchError, combineLatest, EMPTY, startWith, Subject, switchMap } from 'rxjs';
import { Api } from '../../core/api/api';
import { Auth } from '../../core/auth/auth';
import { emptyPage, Project } from '../../core/api/models';
import { errorMessage } from '../../core/api/errors';
import { UI } from '../../shared/ui';
import { ErrorBanner } from '../../shared/feedback';
@Component({
  selector: 'app-projects',
  imports: [...UI, ErrorBanner],
  templateUrl: './projects.html',
})
export class Projects {
  private readonly api = inject(Api);
  readonly auth = inject(Auth);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  readonly data = signal(emptyPage<Project>());
  readonly loading = signal(true);
  readonly error = signal('');
  private readonly refresh = new Subject<void>();
  constructor() {
    combineLatest([this.route.queryParamMap, this.refresh.pipe(startWith(undefined))])
      .pipe(
        switchMap(([params]) => {
          this.loading.set(true);
          this.error.set('');
          this.data.set(emptyPage());
          const page = Math.max(0, Number(params.get('page')) || 0);
          return this.api.projects(page).pipe(
            catchError((error) => {
              this.error.set(errorMessage(error));
              this.loading.set(false);
              return EMPTY;
            }),
          );
        }),
        takeUntilDestroyed(),
      )
      .subscribe((data) => {
        this.data.set(data);
        this.loading.set(false);
      });
  }
  page(page: number) {
    void this.router.navigate([], {
      relativeTo: this.route,
      queryParams: { page },
      queryParamsHandling: 'merge',
    });
  }
  reload() {
    this.refresh.next();
  }
}
