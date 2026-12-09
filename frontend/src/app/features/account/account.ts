import { Component, inject } from '@angular/core';
import { Auth } from '../../core/auth/auth';
import { UI } from '../../shared/ui';
@Component({
  selector: 'app-account',
  imports: UI,
  template:
    '<div class="page narrow"><span class="eyebrow">YOUR ACCOUNT</span><h1>My profile</h1><p class="muted">Your identity across your projects.</p>@if (auth.user(); as user) { <section class="surface profile-card"><span class="avatar large">{{ user.displayName.slice(0, 1).toUpperCase() }}</span><h2>{{ user.displayName }}</h2><dl class="metadata"><div><dt>Email</dt><dd>{{ user.email }}</dd></div><div><dt>Member since</dt><dd>{{ user.createdAt | date: "longDate" }}</dd></div></dl></section> }</div>',
})
export class Account {
  readonly auth = inject(Auth);
}
