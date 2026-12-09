import { Component, inject, signal } from '@angular/core';
import { FormBuilder, Validators } from '@angular/forms';
import { Router } from '@angular/router';
import { MatDialog } from '@angular/material/dialog';
import { firstValueFrom } from 'rxjs';
import { Api } from '../../core/api/api';
import { Project } from '../../core/api/models';
import { changed, errorMessage, formError } from '../../core/api/errors';
import { Workspace } from './workspace';
import { UI } from '../../shared/ui';
import { ConflictPanel, confirm, ErrorBanner } from '../../shared/feedback';
import { fieldMessage, nonblank } from '../../shared/validation';
@Component({
  selector: 'app-project-editor',
  imports: [...UI, ErrorBanner, ConflictPanel],
  templateUrl: './project-editor.html',
})
export class ProjectEditor {
  readonly ws = inject(Workspace, { optional: true });
  private readonly api = inject(Api);
  private readonly router = inject(Router);
  private readonly dialog = inject(MatDialog);
  readonly original = signal<Project | null>(this.ws?.project() || null);
  readonly latest = signal<Project | null>(null);
  readonly busy = signal(false);
  readonly error = signal('');
  readonly success = signal('');
  readonly message = fieldMessage;
  readonly form = inject(FormBuilder).nonNullable.group({
    name: ['', [nonblank, Validators.maxLength(200)]],
    description: ['', Validators.maxLength(5000)],
  });
  constructor() {
    const project = this.original();
    if (project)
      this.form.patchValue({ name: project.name, description: project.description || '' });
  }
  values(project: Project) {
    return { name: project.name, description: project.description || '' };
  }
  resolve(useLatest: boolean) {
    const project = this.latest()!;
    this.original.set(project);
    this.ws?.project.set(project);
    if (useLatest) this.form.patchValue(this.values(project));
    this.latest.set(null);
    this.error.set('');
  }
  async save() {
    this.form.markAllAsTouched();
    if (this.form.invalid || this.busy() || this.latest()) return;
    this.busy.set(true);
    this.error.set('');
    this.success.set('');
    const body = this.form.getRawValue();
    body.name = body.name.trim();
    const project = this.original();
    try {
      const result = await firstValueFrom(
        project
          ? this.api.updateProject(project.id, project.version, body)
          : this.api.createProject(body),
      );
      this.original.set(result);
      this.ws?.project.set(result);
      this.success.set('Project saved.');
      this.form.markAsPristine();
      if (!project) await this.router.navigate(['/projects', result.id, 'overview']);
    } catch (error) {
      this.error.set(formError(error, this.form));
      if (changed(error) && project) {
        try {
          this.latest.set(await firstValueFrom(this.api.project(project.id)));
        } catch (failure) {
          this.error.set(errorMessage(failure));
        }
      }
    } finally {
      this.busy.set(false);
    }
  }
  async remove() {
    const project = this.original();
    if (!project || this.busy() || this.latest()) return;
    if (
      !(await confirm(
        this.dialog,
        'Delete project?',
        '“' +
          project.name +
          '” and all its tasks, comments, and memberships will be permanently deleted.',
      ))
    )
      return;
    this.busy.set(true);
    this.error.set('');
    try {
      await firstValueFrom(this.api.deleteProject(project.id, project.version));
      await this.router.navigateByUrl('/projects');
    } catch (error) {
      this.error.set(errorMessage(error));
      if (changed(error)) {
        try {
          this.latest.set(await firstValueFrom(this.api.project(project.id)));
          this.error.set(
            'The project changed. Review its latest details and confirm deletion again.',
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
