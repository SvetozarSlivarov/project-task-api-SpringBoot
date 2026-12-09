import { Component, inject, signal } from '@angular/core';
import { RouterOutlet, RouterLinkActive } from '@angular/router';
import { Auth } from '../auth/auth';
import { UI } from '../../shared/ui';
import { ErrorBanner, confirm } from '../../shared/feedback';
import { errorMessage } from '../api/errors';
import { MatDialog } from '@angular/material/dialog';
@Component({
  selector: 'app-shell',
  imports: [...UI, RouterOutlet, RouterLinkActive, ErrorBanner],
  template:
    '<a class="skip-link" href="#main-content">Skip to content</a><header class="topbar"><a class="brand" routerLink="/projects" aria-label="Task Manager home"><span class="brand-mark" aria-hidden="true">✓</span><span>Task Manager</span></a><nav aria-label="Main navigation"><a routerLink="/projects" routerLinkActive="active">My Projects</a></nav><div class="user-nav"><a class="profile-link" routerLink="/account" aria-label="My account"><span class="avatar">{{ auth.user()?.displayName?.slice(0, 1)?.toUpperCase() }}</span><span class="profile-name">{{ auth.user()?.displayName }}</span></a><button mat-button (click)="logout()" [disabled]="busy()">Log out</button></div></header><app-error [message]="error()" /><main id="main-content" tabindex="-1"><router-outlet /></main><footer class="app-footer">Task Manager <span>A little clarity. A lot of progress.</span></footer>',
})
export class Shell {
  readonly auth = inject(Auth);
  private readonly dialog = inject(MatDialog);
  readonly busy = signal(false);
  readonly error = signal('');
  async logout() {
    if (
      !(await confirm(
        this.dialog,
        'Log out of all devices?',
        'This ends your sessions on every device.',
        'Log out',
      ))
    )
      return;
    this.busy.set(true);
    this.error.set('');
    try {
      await this.auth.logout();
    } catch (error) {
      this.error.set(errorMessage(error));
    } finally {
      this.busy.set(false);
    }
  }
}
