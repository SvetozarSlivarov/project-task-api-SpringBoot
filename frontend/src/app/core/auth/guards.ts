import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { Auth } from './auth';
import { Api } from '../api/api';
import { firstValueFrom } from 'rxjs';
export const authGuard: CanActivateFn = async (_route, state) => {
  const auth = inject(Auth);
  const router = inject(Router);
  try {
    await auth.initialize();
  } catch {
    return router.createUrlTree(['/login'], {
      queryParams: { returnUrl: state.url, unavailable: 'true' },
    });
  }
  return auth.user()
    ? true
    : router.createUrlTree(['/login'], { queryParams: { returnUrl: state.url } });
};
export const ownerGuard: CanActivateFn = async (route) => {
  const api = inject(Api),
    auth = inject(Auth),
    router = inject(Router);
  const id = Number(route.parent?.paramMap.get('projectId'));
  try {
    const project = await firstValueFrom(api.project(id));
    return (
      project.ownerId === auth.user()?.id || router.createUrlTree(['/projects', id, 'overview'])
    );
  } catch {
    return router.createUrlTree(['/projects']);
  }
};
