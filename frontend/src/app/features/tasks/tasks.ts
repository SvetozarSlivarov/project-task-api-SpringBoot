import { Component, inject, signal } from '@angular/core';
import { FormBuilder } from '@angular/forms';
import { ActivatedRoute, Router } from '@angular/router';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { CdkDragDrop, DragDropModule } from '@angular/cdk/drag-drop';
import {
  catchError,
  combineLatest,
  debounceTime,
  EMPTY,
  firstValueFrom,
  forkJoin,
  map,
  startWith,
  Subject,
  switchMap,
} from 'rxjs';
import { Workspace } from '../projects/workspace';
import {
  emptyPage,
  Page,
  PRIORITIES,
  Query,
  STATUSES,
  STATUS_LABELS,
  Status,
  Task,
} from '../../core/api/models';
import { changed, errorMessage } from '../../core/api/errors';
import { UI } from '../../shared/ui';
import { ErrorBanner } from '../../shared/feedback';
import { PriorityBadge, StatusBadge } from '../../shared/badges';
import { dateRange } from '../../shared/validation';
interface Column {
  status: Status;
  data: Page<Task>;
  busy: boolean;
  error: string;
}
@Component({
  selector: 'app-tasks',
  imports: [...UI, DragDropModule, ErrorBanner, PriorityBadge, StatusBadge],
  templateUrl: './tasks.html',
})
export class Tasks {
  readonly ws = inject(Workspace);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  readonly statuses = STATUSES;
  readonly labels = STATUS_LABELS;
  readonly priorities = PRIORITIES;
  readonly data = signal(emptyPage<Task>());
  readonly columns = signal<Column[]>([]);
  readonly view = signal('list');
  readonly loading = signal(true);
  readonly error = signal('');
  readonly mutationError = signal('');
  readonly pending = signal<Set<number>>(new Set());
  readonly reload = new Subject<void>();
  private query: Query = {};
  private generation = 0;
  readonly filters = inject(FormBuilder).nonNullable.group(
    {
      search: [''],
      status: [''],
      priority: [''],
      assigneeId: [''],
      dueDateFrom: [''],
      dueDateTo: [''],
      overdue: [''],
      sort: ['createdAt,desc'],
    },
    { validators: [dateRange] },
  );
  constructor() {
    this.filters.valueChanges.pipe(debounceTime(300), takeUntilDestroyed()).subscribe(() => {
      if (this.filters.valid) this.navigate({ ...this.filters.getRawValue(), page: 0 });
    });
    combineLatest([this.route.queryParamMap, this.reload.pipe(startWith(undefined))])
      .pipe(
        switchMap(([params]) => {
          this.generation++;
          this.loading.set(true);
          this.error.set('');
          this.data.set(emptyPage());
          this.columns.set([]);
          const values = {
            search: params.get('search') || '',
            status: params.get('status') || '',
            priority: params.get('priority') || '',
            assigneeId: params.get('assigneeId') || '',
            dueDateFrom: params.get('dueDateFrom') || '',
            dueDateTo: params.get('dueDateTo') || '',
            overdue: params.get('overdue') || '',
            sort: params.get('sort') || 'createdAt,desc',
          };
          this.filters.patchValue(values, { emitEvent: false });
          this.view.set(params.get('view') === 'board' ? 'board' : 'list');
          this.query = {
            ...values,
            page: Math.max(0, Math.floor(Number(params.get('page')) || 0)),
            size: Math.min(100, Math.max(1, Math.floor(Number(params.get('size')) || 20))),
          };
          if (
            (values.status && !STATUSES.includes(values.status as Status)) ||
            (values.priority &&
              !PRIORITIES.includes(values.priority as (typeof PRIORITIES)[number])) ||
            !/^(createdAt|dueDate|priority|title),(asc|desc)$/.test(values.sort)
          ) {
            this.error.set('A filter in this link is invalid. Clear filters to continue.');
            this.loading.set(false);
            return EMPTY;
          }
          if (!this.filters.valid) {
            this.error.set('The start date must be on or before the end date.');
            this.loading.set(false);
            return EMPTY;
          }
          const result =
            this.view() === 'board'
              ? forkJoin(
                  STATUSES.filter((status) => !values.status || values.status === status).map(
                    (status) =>
                      this.ws.api
                        .tasks(this.ws.id, { ...this.query, status, page: 0 })
                        .pipe(map((data) => ({ status, data, busy: false, error: '' }))),
                  ),
                ).pipe(map((columns) => ({ columns, data: emptyPage<Task>() })))
              : this.ws.api
                  .tasks(this.ws.id, this.query)
                  .pipe(map((data) => ({ columns: [] as Column[], data })));
          return result.pipe(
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
        this.data.set(result.data);
        this.columns.set(result.columns);
        this.loading.set(false);
      });
  }
  navigate(values: Query) {
    const queryParams = Object.fromEntries(
      Object.entries(values).map(([key, value]) => [key, value === '' ? null : value]),
    );
    void this.router.navigate([], {
      relativeTo: this.route,
      queryParams,
      queryParamsHandling: 'merge',
    });
  }
  setView(view: string) {
    this.navigate({ view, page: 0 });
  }
  reset() {
    this.filters.reset({
      search: '',
      status: '',
      priority: '',
      assigneeId: '',
      dueDateFrom: '',
      dueDateTo: '',
      overdue: '',
      sort: 'createdAt,desc',
    });
  }
  async more(column: Column) {
    if (column.busy || column.data.content.length >= column.data.totalElements) return;
    const generation = this.generation;
    this.columns.update((columns) =>
      columns.map((c) => (c.status === column.status ? { ...c, busy: true, error: '' } : c)),
    );
    try {
      const page = await firstValueFrom(
        this.ws.api.tasks(this.ws.id, {
          ...this.query,
          status: column.status,
          page: column.data.page + 1,
        }),
      );
      if (generation === this.generation)
        this.columns.update((columns) =>
          columns.map((c) =>
            c.status === column.status
              ? {
                  ...c,
                  data: {
                    ...page,
                    content: [
                      ...c.data.content,
                      ...page.content.filter(
                        (task) => !c.data.content.some((existing) => existing.id === task.id),
                      ),
                    ],
                  },
                  busy: false,
                }
              : c,
          ),
        );
    } catch (error) {
      if (generation === this.generation)
        this.columns.update((columns) =>
          columns.map((c) =>
            c.status === column.status ? { ...c, busy: false, error: errorMessage(error) } : c,
          ),
        );
    }
  }
  drop(event: CdkDragDrop<Status, Status, Task>) {
    if (event.previousContainer.data !== event.container.data)
      void this.move(event.item.data, event.container.data);
  }
  async move(task: Task, status: Status) {
    if (task.status === status || this.pending().has(task.id)) return;
    this.pending.update((set) => new Set([...set, task.id]));
    this.mutationError.set('');
    try {
      await firstValueFrom(this.ws.api.status(this.ws.id, task, status));
      this.ws.touch();
      this.reload.next();
    } catch (error) {
      this.mutationError.set(errorMessage(error));
      if (changed(error)) this.reload.next();
    } finally {
      this.pending.update((set) => new Set([...set].filter((id) => id !== task.id)));
    }
  }
}
