import { Component, inject, input, output } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import {
  MAT_DIALOG_DATA,
  MatDialog,
  MatDialogModule,
  MatDialogRef,
} from '@angular/material/dialog';
import { firstValueFrom } from 'rxjs';

@Component({
  selector: 'app-error',
  imports: [MatButtonModule],
  template:
    '@if (message()) { <div class="error-banner" role="alert"><span>{{ message() }}</span>@if (retryable()) { <button mat-button (click)="retry.emit()">Reload</button> }</div> }',
})
export class ErrorBanner {
  readonly message = input('');
  readonly retryable = input(false);
  readonly retry = output<void>();
}

@Component({
  selector: 'app-conflict',
  imports: [MatButtonModule],
  template:
    '<section class="conflict-panel" aria-label="Review changes"><h3>Review changes</h3><p>Your draft is preserved. Compare it with the latest saved values, then choose how to continue.</p><div class="compare-grid"><div><h4>Your draft</h4>@for (entry of draftEntries(); track entry[0]) { <p><strong>{{ entry[0] }}</strong><br>{{ entry[1] ?? "None" }}</p> }</div><div><h4>Latest saved values</h4>@for (entry of currentEntries(); track entry[0]) { <p><strong>{{ entry[0] }}</strong><br>{{ entry[1] ?? "None" }}</p> }</div></div><div class="actions"><button mat-flat-button (click)="keep.emit()">Keep my draft and continue</button><button mat-button (click)="reload.emit()">Use latest values</button></div><p class="muted">Continuing does not save. Review your draft and press Save when ready.</p></section>',
})
export class ConflictPanel {
  readonly draft = input.required<object>();
  readonly current = input.required<object>();
  readonly keep = output<void>();
  readonly reload = output<void>();
  draftEntries() {
    return Object.entries(this.draft());
  }
  currentEntries() {
    return Object.entries(this.current());
  }
}
interface ConfirmData {
  title: string;
  message: string;
  action: string;
}
@Component({
  selector: 'app-confirm',
  imports: [MatDialogModule, MatButtonModule],
  template:
    '<h2 mat-dialog-title>{{ data.title }}</h2><mat-dialog-content><p>{{ data.message }}</p></mat-dialog-content><mat-dialog-actions align="end"><button mat-button [mat-dialog-close]="false" cdkFocusInitial>Cancel</button><button mat-flat-button [mat-dialog-close]="true">{{ data.action }}</button></mat-dialog-actions>',
})
export class ConfirmDialog {
  readonly data = inject<ConfirmData>(MAT_DIALOG_DATA);
  readonly ref = inject(MatDialogRef<ConfirmDialog>);
}
export function confirm(
  dialog: MatDialog,
  title: string,
  message: string,
  action = 'Delete',
): Promise<boolean> {
  return firstValueFrom(
    dialog
      .open(ConfirmDialog, {
        data: { title, message, action },
        width: '460px',
        maxWidth: '95vw',
        autoFocus: 'first-tabbable',
      })
      .afterClosed(),
  ).then(Boolean);
}
