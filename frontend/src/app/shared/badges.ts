import { Component, input } from '@angular/core';
import { Priority, Status, STATUS_LABELS } from '../core/api/models';
@Component({ selector: 'app-status', templateUrl: './status.html' })
export class StatusBadge {
  readonly status = input.required<Status>();
  readonly labels = STATUS_LABELS;
}
@Component({ selector: 'app-priority', templateUrl: './priority.html' })
export class PriorityBadge {
  readonly priority = input.required<Priority>();
}
