import { Component, computed, inject, Injectable, signal } from '@angular/core';
import { ActivatedRoute, RouterLinkActive, RouterOutlet } from '@angular/router';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { catchError, EMPTY, firstValueFrom, forkJoin, switchMap } from 'rxjs';
import { Api } from '../../core/api/api';
import { Member, Project } from '../../core/api/models';
import { Auth } from '../../core/auth/auth';
import { errorMessage } from '../../core/api/errors';
import { UI } from '../../shared/ui';
import { ErrorBanner } from '../../shared/feedback';
import { Access } from '../../core/api/access';
import { HttpErrorResponse } from '@angular/common/http';
import { Router } from '@angular/router';
import { debounceTime, filter } from 'rxjs';
@Injectable()
export class Workspace {
  readonly api = inject(Api);
  readonly auth = inject(Auth);
  readonly project = signal<Project | null>(null);
  readonly members = signal<Member[]>([]);
  readonly owner = computed(() => this.project()?.ownerId === this.auth.user()?.id);
  readonly revision = signal(0);
  get id() {
    return this.project()!.id;
  }
  name(id: number | null) {
    return id === null
      ? 'Unassigned'
      : this.members().find((m) => m.userId === id)?.displayName || 'Former member';
  }
  async refresh() {
    const result = await firstValueFrom(
      forkJoin({ project: this.api.project(this.id), members: this.api.members(this.id) }),
    );
    this.project.set(result.project);
    this.members.set(result.members);
    this.revision.update((value) => value + 1);
  }
  touch() {
    this.revision.update((value) => value + 1);
  }
}
@Component({
  selector: 'app-workspace',
  providers: [Workspace],
  imports: [...UI, RouterLinkActive, RouterOutlet, ErrorBanner],
  templateUrl: './workspace.html',
})
export class WorkspacePage {
  readonly ws = inject(Workspace);
  private readonly route = inject(ActivatedRoute);
  readonly loading = signal(true);
  readonly error = signal('');
  constructor() {
    const router = inject(Router);
    inject(Access)
      .denied.pipe(
        filter((id) => this.ws.project()?.id === id),
        debounceTime(50),
        takeUntilDestroyed(),
      )
      .subscribe(async (id) => {
        try {
          await firstValueFrom(this.ws.api.project(id));
        } catch (error) {
          if (error instanceof HttpErrorResponse && [403, 404].includes(error.status)) {
            this.ws.project.set(null);
            this.ws.members.set([]);
            await router.navigate(['/projects'], { queryParams: { accessChanged: 'true' } });
          }
        }
      });
    this.route.paramMap
      .pipe(
        switchMap((params) => {
          this.loading.set(true);
          this.error.set('');
          this.ws.project.set(null);
          this.ws.members.set([]);
          return forkJoin({
            project: this.ws.api.project(Number(params.get('projectId'))),
            members: this.ws.api.members(Number(params.get('projectId'))),
          }).pipe(
            catchError((error) => {
              this.error.set(errorMessage(error));
              this.loading.set(false);
              return EMPTY;
            }),
          );
        }),
        takeUntilDestroyed(),
      )
      .subscribe((result) => {
        this.ws.project.set(result.project);
        this.ws.members.set(result.members);
        this.loading.set(false);
      });
  }
  async load() {
    this.loading.set(true);
    this.error.set('');
    try {
      const id = Number(this.route.snapshot.paramMap.get('projectId'));
      const result = await firstValueFrom(
        forkJoin({ project: this.ws.api.project(id), members: this.ws.api.members(id) }),
      );
      this.ws.project.set(result.project);
      this.ws.members.set(result.members);
    } catch (error) {
      this.ws.project.set(null);
      this.error.set(errorMessage(error));
    } finally {
      this.loading.set(false);
    }
  }
}
