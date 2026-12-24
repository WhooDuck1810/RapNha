import { Routes } from '@angular/router';
import { loginGuard } from './account/login-guard';

export const routes: Routes = [
  {
    path: '',
    canActivate: [loginGuard],
    loadComponent: () => import('./home/home').then((m) => m.Home),
  },
  {
    path: 'rap/:code',
    canActivate: [loginGuard],
    loadComponent: () => import('./room/room').then((m) => m.RoomPage),
  },
  {
    path: 'rieng-tu',
    loadComponent: () => import('./privacy/privacy').then((m) => m.Privacy),
  },
  {
    path: 'lich-su',
    canActivate: [loginGuard],
    loadComponent: () => import('./history/history').then((m) => m.History),
  },
  {
    path: 'dang-nhap',
    loadComponent: () => import('./login/login').then((m) => m.Login),
  },
  {
    path: 'tai-khoan',
    canActivate: [loginGuard],
    loadComponent: () => import('./settings/settings').then((m) => m.Settings),
  },
  { path: '**', redirectTo: '' },
];
