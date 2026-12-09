import { Component, inject, signal } from '@angular/core';
import { FormBuilder, Validators } from '@angular/forms';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MatDialog } from '@angular/material/dialog';
import { firstValueFrom } from 'rxjs';
import { Workspace } from '../projects/workspace';
import { Member, User } from '../../core/api/models';
import { errorMessage, formError } from '../../core/api/errors';
import { UI } from '../../shared/ui';
import { confirm, ErrorBanner } from '../../shared/feedback';
import { fieldMessage } from '../../shared/validation';
@Component({ selector: 'app-team', imports: [...UI, ErrorBanner], templateUrl: './team.html' })
export class Team {
  readonly ws = inject(Workspace);
  private readonly dialog = inject(MatDialog);
  readonly busy = signal(false);
  readonly error = signal('');
  readonly success = signal('');
  readonly found = signal<User | null>(null);
  readonly message = fieldMessage;
  readonly form = inject(FormBuilder).nonNullable.group({
    email: ['', [Validators.required, Validators.email, Validators.maxLength(255)]],
  });
  constructor() {
    this.form.controls.email.valueChanges
      .pipe(takeUntilDestroyed())
      .subscribe(() => this.found.set(null));
  }
  async lookup() {
    this.form.markAllAsTouched();
    if (this.form.invalid || this.busy()) return;
    this.busy.set(true);
    this.error.set('');
    this.success.set('');
    const email = this.form.getRawValue().email.trim();
    try {
      const user = await firstValueFrom(this.ws.api.lookup(email));
      if (this.form.getRawValue().email.trim() === email) this.found.set(user);
    } catch (error) {
      this.error.set(formError(error, this.form));
    } finally {
      this.busy.set(false);
    }
  }
  async add() {
    const user = this.found();
    if (!user || this.busy()) return;
    this.busy.set(true);
    this.error.set('');
    try {
      await firstValueFrom(this.ws.api.addMember(this.ws.id, user.email));
      this.found.set(null);
      this.form.reset();
      this.success.set(user.displayName + ' is now a project member.');
      await this.ws.refresh();
    } catch (error) {
      this.error.set(formError(error, this.form));
    } finally {
      this.busy.set(false);
    }
  }
  async remove(member: Member) {
    if (
      this.busy() ||
      !(await confirm(
        this.dialog,
        'Remove ' + member.displayName + '?',
        'They will lose project access immediately. Their tasks will become unassigned; their comments will remain.',
        'Remove member',
      ))
    )
      return;
    this.busy.set(true);
    this.error.set('');
    try {
      await firstValueFrom(this.ws.api.removeMember(this.ws.id, member.userId));
      this.success.set(member.displayName + ' was removed.');
      await this.ws.refresh();
    } catch (error) {
      this.error.set(errorMessage(error));
    } finally {
      this.busy.set(false);
    }
  }
  async reload() {
    this.error.set('');
    try {
      await this.ws.refresh();
    } catch (error) {
      this.error.set(errorMessage(error));
    }
  }
}
