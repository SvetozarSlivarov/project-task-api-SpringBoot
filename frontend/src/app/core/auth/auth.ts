import { HttpBackend, HttpClient, HttpErrorResponse, HttpHeaders } from '@angular/common/http';
import { inject, Injectable, signal } from '@angular/core';
import { Router } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { User } from '../api/models';
import { Csrf } from './csrf';

export function safeReturn(value: string | null | undefined): string {
  return value && /^\/(projects(?:\/|\?|$)|account(?:\?|$))/.test(value) && !value.includes('\\')
    ? value
    : '/projects';
}
@Injectable({ providedIn: 'root' })
export class Auth {
  private readonly http = new HttpClient(inject(HttpBackend));
  private readonly csrf = inject(Csrf);
  private readonly router = inject(Router);
  readonly user = signal<User | null>(null);
  readonly ready = signal(false);
  private initializing?: Promise<void>;
  private refreshing?: Promise<User>;
  private epoch = 0;
  private previousUserId: number | null = null;
  private readonly channel =
    typeof BroadcastChannel !== 'undefined' ? new BroadcastChannel('task-manager-session') : null;

  constructor() {
    this.channel?.addEventListener('message', (event) => {
      if (event.data === 'logout') this.expire(false);
      if (event.data === 'login') {
        this.csrf.clear();
        void this.me()
          .then(async (user) => {
            const switched = this.user()?.id !== user.id;
            this.epoch++;
            if (switched) {
              this.user.set(null);
              await this.router.navigateByUrl('/login');
            }
            this.user.set(user);
            this.previousUserId = user.id;
            if (switched) await this.router.navigateByUrl('/projects');
          })
          .catch((error) => {
            if (error instanceof HttpErrorResponse && error.status === 401) this.expire(false);
          });
      }
    });
  }
  private me() {
    return firstValueFrom(this.http.get<User>('/api/users/me', { withCredentials: true }));
  }
  async initialize(): Promise<void> {
    if (this.ready()) return;
    if (!this.initializing)
      this.initializing = (async () => {
        try {
          const user = await this.me();
          this.user.set(user);
          this.previousUserId = user.id;
        } catch (error) {
          if (!(error instanceof HttpErrorResponse) || error.status !== 401) throw error;
          try {
            this.user.set(await this.recover());
          } catch (failure) {
            if (!(failure instanceof HttpErrorResponse) || failure.status !== 401) throw failure;
          }
        }
        this.ready.set(true);
      })().finally(() => {
        this.initializing = undefined;
      });
    return this.initializing;
  }
  private async post<T>(path: string, body: unknown): Promise<T> {
    const csrf = await this.csrf.get();
    return firstValueFrom(
      this.http.post<T>('/api/auth/' + path, body, {
        withCredentials: true,
        headers: new HttpHeaders({ [csrf.headerName]: csrf.token }),
      }),
    );
  }
  async login(email: string, password: string) {
    const user = await this.post<User>('login', { email, password });
    const switched = this.previousUserId !== null && this.previousUserId !== user.id;
    this.previousUserId = user.id;
    this.epoch++;
    this.csrf.clear();
    this.user.set(user);
    this.ready.set(true);
    this.channel?.postMessage('login');
    return switched;
  }
  register(displayName: string, email: string, password: string) {
    return this.post<User>('register', { displayName, email, password });
  }
  async logout() {
    await this.post<void>('logout', {});
    this.expire(true);
  }
  expire(broadcast = true) {
    this.epoch++;
    this.user.set(null);
    this.csrf.clear();
    this.ready.set(true);
    if (broadcast) this.channel?.postMessage('logout');
    const returnUrl = safeReturn(this.router.url);
    void this.router.navigate(['/login'], { queryParams: { returnUrl } });
  }
  recover(): Promise<User> {
    if (this.refreshing) return this.refreshing;
    const epoch = this.epoch;
    const recover = async () => {
      // Another tab may have already rotated the browser's shared cookies.
      try {
        return await this.me();
      } catch (error) {
        if (!(error instanceof HttpErrorResponse) || error.status !== 401) throw error;
      }
      try {
        await this.post<void>('refresh', {});
      } catch (error) {
        if (!(error instanceof HttpErrorResponse) || ![401, 403].includes(error.status))
          throw error;
        await new Promise((resolve) => setTimeout(resolve, 500));
        try {
          return await this.me();
        } catch (failure) {
          if (
            error.status !== 403 ||
            !(failure instanceof HttpErrorResponse) ||
            failure.status !== 401
          )
            throw failure;
          // A concurrent anonymous handshake can replace the shared CSRF cookie.
          this.csrf.clear();
          await this.post<void>('refresh', {});
          return this.me();
        }
      }
      return this.me();
    };
    const promise =
      typeof navigator !== 'undefined' && navigator.locks
        ? navigator.locks.request('task-manager-refresh', recover)
        : recover();
    this.refreshing = promise
      .then(async (user) => {
        if (epoch !== this.epoch) throw new HttpErrorResponse({ status: 401 });
        const switched = this.user() && this.user()?.id !== user.id;
        if (switched) {
          this.user.set(null);
          await this.router.navigateByUrl('/login');
        }
        this.user.set(user);
        this.previousUserId = user.id;
        if (switched) await this.router.navigateByUrl('/projects');
        return user;
      })
      .finally(() => {
        this.refreshing = undefined;
      });
    return this.refreshing;
  }
}
