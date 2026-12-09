import { Component } from '@angular/core';
import { UI } from '../../shared/ui';
@Component({
  selector: 'app-unavailable',
  imports: UI,
  template:
    '<div class="page narrow empty-state"><span class="eyebrow">PAGE UNAVAILABLE</span><h1>Let’s get you back on track.</h1><p>This page could not be found or is no longer available.</p><a mat-flat-button routerLink="/projects">Go to My Projects</a></div>',
})
export class Unavailable {}
