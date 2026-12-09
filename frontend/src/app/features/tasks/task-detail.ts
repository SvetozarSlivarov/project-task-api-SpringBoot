import { Component, inject, signal } from '@angular/core';
import { FormControl } from '@angular/forms';
import { ActivatedRoute, Router } from '@angular/router';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MatDialog } from '@angular/material/dialog';
import { catchError, EMPTY, firstValueFrom, switchMap } from 'rxjs';
import { Workspace } from '../projects/workspace';
import { STATUSES, STATUS_LABELS, Status, Task } from '../../core/api/models';
import { changed, errorMessage } from '../../core/api/errors';
import { UI } from '../../shared/ui';
import { ConflictPanel, confirm, ErrorBanner } from '../../shared/feedback';
import { PriorityBadge, StatusBadge } from '../../shared/badges';
import { Comments } from '../comments/comments';
@Component({
  selector: 'app-task-detail',
  imports: [...UI, ErrorBanner, ConflictPanel, PriorityBadge, StatusBadge, Comments],
  templateUrl: './task-detail.html',
})
export class TaskDetail {
  readonly ws = inject(Workspace);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly dialog = inject(MatDialog);
  readonly task = signal<Task | null>(null);
  readonly latest = signal<Task | null>(null);
  readonly loading = signal(true);
  readonly busy = signal(false);
  readonly error = signal('');
  readonly statuses = STATUSES;
  readonly labels = STATUS_LABELS;
  readonly status = new FormControl<Status>('TODO', { nonNullable: true });
  constructor() {
    this.route.paramMap
      .pipe(
        switchMap((params) => {
          this.loading.set(true);
          this.task.set(null);
          return this.ws.api.task(this.ws.id, Number(params.get('taskId'))).pipe(
            catchError((error) => {
              this.error.set(errorMessage(error));
              this.loading.set(false);
              return EMPTY;
            }),
          );
        }),
        takeUntilDestroyed(),
      )
      .subscribe((task) => {
        this.task.set(task);
        this.status.setValue(task.status);
        this.loading.set(false);
      });
  }
  async load() {
    this.error.set('');
    this.loading.set(true);
    try {
      const task = await firstValueFrom(
        this.ws.api.task(this.ws.id, Number(this.route.snapshot.paramMap.get('taskId'))),
      );
      this.task.set(task);
      this.status.setValue(task.status);
      this.latest.set(null);
    } catch (error) {
      this.task.set(null);
      this.error.set(errorMessage(error));
    } finally {
      this.loading.set(false);
    }
  }
  resolve(useLatest: boolean) {
    const task = this.latest()!;
    this.task.set(task);
    if (useLatest) this.status.setValue(task.status);
    this.latest.set(null);
    this.error.set('');
  }
  async applyStatus() {
    const task = this.task();
    if (!task || this.busy() || this.latest() || task.status === this.status.value) return;
    this.busy.set(true);
    this.error.set('');
    try {
      this.task.set(await firstValueFrom(this.ws.api.status(this.ws.id, task, this.status.value)));
      this.ws.touch();
    } catch (error) {
      this.error.set(errorMessage(error));
      if (changed(error)) {
        try {
          this.latest.set(await firstValueFrom(this.ws.api.task(this.ws.id, task.id)));
        } catch (failure) {
          this.error.set(errorMessage(failure));
        }
      }
    } finally {
      this.busy.set(false);
    }
  }
  async remove() {
    const task = this.task();
    if (
      !task ||
      this.busy() ||
      this.latest() ||
      !(await confirm(
        this.dialog,
        'Delete task?',
        '“' + task.title + '” and its comments will be permanently deleted.',
      ))
    )
      return;
    this.busy.set(true);
    this.error.set('');
    try {
      await firstValueFrom(this.ws.api.deleteTask(this.ws.id, task));
      this.ws.touch();
      await this.router.navigate(['/projects', this.ws.id, 'tasks']);
    } catch (error) {
      this.error.set(errorMessage(error));
      if (changed(error)) {
        try {
          this.task.set(await firstValueFrom(this.ws.api.task(this.ws.id, task.id)));
          this.error.set(
            'This task changed. Review the updated details and confirm deletion again.',
          );
        } catch (failure) {
          this.error.set(errorMessage(failure));
        }
      }
    } finally {
      this.busy.set(false);
    }
  }
}
