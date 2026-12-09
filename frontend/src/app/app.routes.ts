import { Routes } from '@angular/router';
import { authGuard, ownerGuard } from './core/auth/guards';
export const routes: Routes = [
  {
    path: 'login',
    loadComponent: () => import('./features/auth/auth-page').then((m) => m.AuthPage),
  },
  {
    path: 'register',
    loadComponent: () => import('./features/auth/auth-page').then((m) => m.AuthPage),
  },
  {
    path: '',
    canActivate: [authGuard],
    loadComponent: () => import('./core/layout/shell').then((m) => m.Shell),
    children: [
      { path: '', pathMatch: 'full', redirectTo: 'projects' },
      {
        path: 'account',
        loadComponent: () => import('./features/account/account').then((m) => m.Account),
      },
      {
        path: 'projects',
        pathMatch: 'full',
        loadComponent: () => import('./features/projects/projects').then((m) => m.Projects),
      },
      {
        path: 'projects/new',
        loadComponent: () =>
          import('./features/projects/project-editor').then((m) => m.ProjectEditor),
      },
      {
        path: 'projects/:projectId',
        loadComponent: () => import('./features/projects/workspace').then((m) => m.WorkspacePage),
        children: [
          { path: '', pathMatch: 'full', redirectTo: 'overview' },
          {
            path: 'overview',
            loadComponent: () => import('./features/projects/overview').then((m) => m.Overview),
          },
          { path: 'team', loadComponent: () => import('./features/team/team').then((m) => m.Team) },
          {
            path: 'settings',
            canActivate: [ownerGuard],
            loadComponent: () =>
              import('./features/projects/project-editor').then((m) => m.ProjectEditor),
          },
          {
            path: 'tasks',
            pathMatch: 'full',
            loadComponent: () => import('./features/tasks/tasks').then((m) => m.Tasks),
          },
          {
            path: 'tasks/new',
            loadComponent: () => import('./features/tasks/task-editor').then((m) => m.TaskEditor),
          },
          {
            path: 'tasks/:taskId/edit',
            loadComponent: () => import('./features/tasks/task-editor').then((m) => m.TaskEditor),
          },
          {
            path: 'tasks/:taskId',
            loadComponent: () => import('./features/tasks/task-detail').then((m) => m.TaskDetail),
          },
        ],
      },
      {
        path: '**',
        loadComponent: () => import('./core/layout/unavailable').then((m) => m.Unavailable),
      },
    ],
  },
];
