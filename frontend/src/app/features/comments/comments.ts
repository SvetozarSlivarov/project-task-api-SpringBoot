import { Component, effect, inject, input, signal } from '@angular/core';
import { FormBuilder, Validators } from '@angular/forms';
import { MatDialog } from '@angular/material/dialog';
import { firstValueFrom } from 'rxjs';
import { Workspace } from '../projects/workspace';
import { Comment, emptyPage } from '../../core/api/models';
import { changed, errorMessage, formError } from '../../core/api/errors';
import { UI } from '../../shared/ui';
import { ConflictPanel, confirm, ErrorBanner } from '../../shared/feedback';
import { fieldMessage, nonblank } from '../../shared/validation';
@Component({
  selector: 'app-comments',
  imports: [...UI, ErrorBanner, ConflictPanel],
  templateUrl: './comments.html',
})
export class Comments {
  readonly ws = inject(Workspace);
  readonly taskId = input.required<number>();
  private readonly dialog = inject(MatDialog);
  private readonly fb = inject(FormBuilder);
  readonly data = signal(emptyPage<Comment>());
  readonly loading = signal(true);
  readonly busy = signal(false);
  readonly error = signal('');
  readonly editing = signal<Comment | null>(null);
  readonly latest = signal<Comment | null>(null);
  readonly message = fieldMessage;
  readonly form = this.fb.nonNullable.group({
    content: ['', [nonblank, Validators.maxLength(10000)]],
  });
  readonly editForm = this.fb.nonNullable.group({
    content: ['', [nonblank, Validators.maxLength(10000)]],
  });
  private generation = 0;
  constructor() {
    effect(() => {
      this.taskId();
      this.editing.set(null);
      this.form.reset();
      void this.load(0);
    });
  }
  async load(page = this.data().page) {
    const generation = ++this.generation;
    this.loading.set(true);
    this.error.set('');
    try {
      const result = await firstValueFrom(this.ws.api.comments(this.ws.id, this.taskId(), page));
      if (generation === this.generation) this.data.set(result);
    } catch (error) {
      if (generation === this.generation) {
        this.data.set(emptyPage());
        this.error.set(errorMessage(error));
      }
    } finally {
      if (generation === this.generation) this.loading.set(false);
    }
  }
  edit(comment: Comment) {
    this.editing.set(comment);
    this.latest.set(null);
    this.error.set('');
    this.editForm.reset({ content: comment.content });
  }
  async find(id: number): Promise<Comment | null> {
    let page = 0;
    let totalPages = 1;
    do {
      const result = await firstValueFrom(this.ws.api.comments(this.ws.id, this.taskId(), page));
      const comment = result.content.find((c) => c.id === id);
      if (comment) return comment;
      totalPages = result.totalPages;
      page++;
    } while (page < totalPages);
    return null;
  }
  resolve(useLatest: boolean) {
    const comment = this.latest()!;
    this.editing.set(comment);
    if (useLatest) this.editForm.patchValue({ content: comment.content });
    this.latest.set(null);
    this.error.set('');
  }
  async save() {
    const comment = this.editing();
    this.editForm.markAllAsTouched();
    if (!comment || this.editForm.invalid || this.busy() || this.latest()) return;
    this.busy.set(true);
    this.error.set('');
    try {
      await firstValueFrom(
        this.ws.api.updateComment(
          this.ws.id,
          this.taskId(),
          comment,
          this.editForm.getRawValue().content.trim(),
        ),
      );
      this.editing.set(null);
      await this.load();
    } catch (error) {
      this.error.set(formError(error, this.editForm));
      if (changed(error)) {
        try {
          const current = await this.find(comment.id);
          this.latest.set(current);
          if (!current)
            this.error.set(
              'This comment was deleted. Your draft is preserved; you can copy it into a new comment.',
            );
        } catch (failure) {
          this.error.set(errorMessage(failure));
        }
      }
    } finally {
      this.busy.set(false);
    }
  }
  async post() {
    this.form.markAllAsTouched();
    if (this.form.invalid || this.busy()) return;
    this.busy.set(true);
    this.error.set('');
    try {
      await firstValueFrom(
        this.ws.api.createComment(
          this.ws.id,
          this.taskId(),
          this.form.getRawValue().content.trim(),
        ),
      );
      this.form.reset();
      const first = await firstValueFrom(this.ws.api.comments(this.ws.id, this.taskId(), 0));
      await this.load(Math.max(0, first.totalPages - 1));
    } catch (error) {
      this.error.set(formError(error, this.form));
    } finally {
      this.busy.set(false);
    }
  }
  async remove(comment: Comment) {
    if (
      this.busy() ||
      !(await confirm(this.dialog, 'Delete comment?', 'This comment will be permanently deleted.'))
    )
      return;
    this.busy.set(true);
    this.error.set('');
    try {
      await firstValueFrom(this.ws.api.deleteComment(this.ws.id, this.taskId(), comment));
      if (this.editing()?.id === comment.id) this.editing.set(null);
      await this.load();
    } catch (error) {
      this.error.set(errorMessage(error));
      if (changed(error)) {
        await this.load();
        this.error.set('This comment changed. Review its latest text and confirm deletion again.');
      }
    } finally {
      this.busy.set(false);
    }
  }
}
