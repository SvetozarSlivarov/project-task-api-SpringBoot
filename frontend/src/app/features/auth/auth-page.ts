import { Component, inject, signal } from '@angular/core';
import { FormBuilder, Validators } from '@angular/forms';
import { ActivatedRoute, Router } from '@angular/router';
import { Auth, safeReturn } from '../../core/auth/auth';
import { UI } from '../../shared/ui';
import { ErrorBanner } from '../../shared/feedback';
import { fieldMessage, matchingPasswords, nonblank, passwordBytes } from '../../shared/validation';
import { formError } from '../../core/api/errors';
@Component({ selector: 'app-auth', imports: [...UI, ErrorBanner], templateUrl: './auth-page.html' })
export class AuthPage {
  private readonly auth = inject(Auth);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);
  private readonly fb = inject(FormBuilder);
  readonly register = this.route.snapshot.routeConfig?.path === 'register';
  readonly busy = signal(false);
  readonly error = signal(
    this.route.snapshot.queryParamMap.has('unavailable')
      ? 'The service is temporarily unavailable. Please try again.'
      : '',
  );
  readonly success = signal(
    this.route.snapshot.queryParamMap.has('registered')
      ? 'Account created. Log in to get started.'
      : '',
  );
  readonly message = fieldMessage;
  readonly form = this.fb.nonNullable.group(
    {
      displayName: ['', this.register ? [nonblank, Validators.maxLength(100)] : []],
      email: ['', [Validators.required, Validators.email, Validators.maxLength(255)]],
      password: [
        '',
        this.register
          ? [Validators.required, Validators.minLength(8), passwordBytes]
          : [Validators.required],
      ],
      confirmPassword: ['', this.register ? [Validators.required] : []],
    },
    { validators: this.register ? [matchingPasswords] : [] },
  );
  async submit() {
    this.form.markAllAsTouched();
    if (this.form.invalid || this.busy()) return;
    this.busy.set(true);
    this.error.set('');
    const { displayName, email, password } = this.form.getRawValue();
    try {
      if (this.register) {
        await this.auth.register(displayName.trim(), email.trim(), password);
        await this.router.navigate(['/login'], {
          queryParams: {
            registered: 'true',
            returnUrl: safeReturn(this.route.snapshot.queryParamMap.get('returnUrl')),
          },
        });
      } else {
        const switched = await this.auth.login(email.trim(), password);
        await this.router.navigateByUrl(
          switched ? '/projects' : safeReturn(this.route.snapshot.queryParamMap.get('returnUrl')),
        );
      }
    } catch (error) {
      this.error.set(formError(error, this.form));
    } finally {
      this.busy.set(false);
    }
  }
}
