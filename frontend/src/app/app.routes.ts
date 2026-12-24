import { Routes } from '@angular/router';

export const routes: Routes = [
  {
    path: '',
    loadComponent: () => import('./home/home').then((m) => m.Home),
  },
  {
    path: 'rap/:code',
    loadComponent: () => import('./room/room').then((m) => m.RoomPage),
  },
  {
    path: 'rieng-tu',
    loadComponent: () => import('./privacy/privacy').then((m) => m.Privacy),
  },
  {
    path: 'lich-su',
    loadComponent: () => import('./history/history').then((m) => m.History),
  },
  { path: '**', redirectTo: '' },
];
