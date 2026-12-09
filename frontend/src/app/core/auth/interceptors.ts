import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { catchError, from, switchMap, throwError } from 'rxjs';
import { Auth } from './auth';
import { Csrf } from './csrf';
import { Access } from '../api/access';
export const csrfInterceptor: HttpInterceptorFn = (request, next) => {
  if (!request.url.startsWith('/api/')) return next(request);
  const authenticated = request.clone({ withCredentials: true });
  if (['GET', 'HEAD', 'OPTIONS'].includes(request.method)) return next(authenticated);
  return from(inject(Csrf).get()).pipe(
    switchMap((csrf) =>
      next(authenticated.clone({ setHeaders: { [csrf.headerName]: csrf.token } })),
    ),
  );
};
export const sessionInterceptor: HttpInterceptorFn = (request, next) => {
  if (
    !request.url.startsWith('/api/') ||
    request.url.startsWith('/api/auth/') ||
    request.url === '/api/csrf'
  )
    return next(request);
  const auth = inject(Auth);
  const access = inject(Access);
  return next(request).pipe(
    catchError((error) => {
      if (error instanceof HttpErrorResponse && [403, 404].includes(error.status)) {
        const projectId = request.url.match(/^\/api\/projects\/(\d+)\//)?.[1];
        if (projectId) access.denied.next(Number(projectId));
      }
      if (!(error instanceof HttpErrorResponse) || error.status !== 401)
        return throwError(() => error);
      const userId = auth.user()?.id;
      return from(auth.recover()).pipe(
        catchError((failure) => {
          if (failure instanceof HttpErrorResponse && failure.status === 401) auth.expire();
          return throwError(() => failure);
        }),
        switchMap((user) =>
          userId !== undefined && user.id !== userId
            ? throwError(() => new HttpErrorResponse({ status: 401 }))
            : next(request),
        ),
        catchError((failure) => {
          if (failure instanceof HttpErrorResponse && failure.status === 401 && auth.user())
            auth.expire();
          return throwError(() => failure);
        }),
      );
    }),
  );
};
