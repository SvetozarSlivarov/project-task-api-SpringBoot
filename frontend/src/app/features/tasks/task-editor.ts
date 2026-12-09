import { Component, inject, signal } from '@angular/core';
import { FormBuilder, Validators } from '@angular/forms';
import { ActivatedRoute, Router } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { Workspace } from '../projects/workspace';
import { PRIORITIES, Priority, Task, TaskDraft } from '../../core/api/models';
import { changed, errorMessage, formError } from '../../core/api/errors';
import { UI } from '../../shared/ui';
import { ConflictPanel, ErrorBanner } from '../../shared/feedback';
import { fieldMessage, nonblank } from '../../shared/validation';
@Component({
  selector: 'app-task-editor',
  imports: [...UI, ConflictPanel, ErrorBanner],
  templateUrl: './task-editor.html',
})
export class TaskEditor {
  readonly ws = inject(Workspace);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  readonly taskId = Number(this.route.snapshot.paramMap.get('taskId')) || null;
  readonly original = signal<Task | null>(null);
  readonly latest = signal<Task | null>(null);
  readonly loading = signal(!!this.taskId);
  readonly busy = signal(false);
  readonly error = signal('');
  readonly message = fieldMessage;
  readonly priorities = PRIORITIES;
  readonly form = inject(FormBuilder).group({
    title: ['', [nonblank, Validators.maxLength(300)]],
    description: ['', Validators.maxLength(10000)],
    priority: ['MEDIUM' as Priority, Validators.required],
    assigneeId: [null as number | null],
    dueDate: [''],
  });
  constructor() {
    if (this.taskId) void this.load();
  }
  values(task: Task): TaskDraft {
    return {
      title: task.title,
      description: task.description || '',
      priority: task.priority,
      assigneeId: task.assigneeId,
      dueDate: task.dueDate,
    };
  }
  display(task: Task) {
    return {
      Title: task.title,
      Description: task.description,
      Priority: task.priority,
      Assignee: this.ws.name(task.assigneeId),
      'Due date': task.dueDate,
    };
  }
  draftDisplay() {
    const draft = this.draft();
    return {
      Title: draft.title,
      Description: draft.description,
      Priority: draft.priority,
      Assignee: this.ws.name(draft.assigneeId),
      'Due date': draft.dueDate,
    };
  }
  draft(): TaskDraft {
    const value = this.form.getRawValue();
    return {
      title: (value.title || '').trim(),
      description: value.description || '',
      priority: value.priority || 'MEDIUM',
      assigneeId: value.assigneeId,
      dueDate: value.dueDate || null,
    };
  }
  async load() {
    this.loading.set(true);
    this.error.set('');
    try {
      const task = await firstValueFrom(this.ws.api.task(this.ws.id, this.taskId!));
      this.original.set(task);
      this.form.patchValue({ ...this.values(task), dueDate: task.dueDate || '' });
    } catch (error) {
      this.error.set(errorMessage(error));
    } finally {
      this.loading.set(false);
    }
  }
  resolve(useLatest: boolean) {
    const task = this.latest()!;
    this.original.set(task);
    if (useLatest) this.form.patchValue({ ...this.values(task), dueDate: task.dueDate || '' });
    this.latest.set(null);
    this.error.set('');
  }
  async save() {
    this.form.markAllAsTouched();
    if (this.form.invalid || this.busy() || this.latest() || (this.taskId && !this.original()))
      return;
    this.busy.set(true);
    this.error.set('');
    const task = this.original();
    try {
      const result = await firstValueFrom(
        task
          ? this.ws.api.updateTask(this.ws.id, task.id, task.version, this.draft())
          : this.ws.api.createTask(this.ws.id, this.draft()),
      );
      this.ws.touch();
      await this.router.navigate(['/projects', this.ws.id, 'tasks', result.id]);
    } catch (error) {
      this.error.set(formError(error, this.form));
      if (changed(error) && task) {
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
}
