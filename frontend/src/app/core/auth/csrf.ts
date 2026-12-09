import { HttpBackend, HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { firstValueFrom } from 'rxjs';
export interface CsrfToken {
  token: string;
  headerName: string;
}
@Injectable({ providedIn: 'root' })
export class Csrf {
  private readonly http = new HttpClient(inject(HttpBackend));
  private pending?: Promise<CsrfToken>;
  private generation = 0;
  clear() {
    this.generation++;
    this.pending = undefined;
  }
  get(): Promise<CsrfToken> {
    if (!this.pending) {
      const generation = this.generation;
      const pending = firstValueFrom(
        this.http.get<CsrfToken>('/api/csrf', { withCredentials: true }),
      );
      this.pending = pending.catch((error) => {
        if (this.generation === generation) this.pending = undefined;
        throw error;
      });
    }
    return this.pending;
  }
}
