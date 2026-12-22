import { Component } from '@angular/core';
import { RouterLink, RouterLinkActive } from '@angular/router';

@Component({selector:'app-public-header',standalone:true,imports:[RouterLink,RouterLinkActive],template:`
<header class="border-b border-line bg-card">
  <div class="mx-auto flex max-w-6xl flex-wrap items-center justify-between gap-2 px-4">
    <a routerLink="/recherche" class="flex min-h-14 items-center text-lg font-bold text-brand">ProPilote</a>
    <nav aria-label="Espace particulier" class="flex flex-wrap">
      <a routerLink="/recherche" routerLinkActive="!text-brand" class="flex min-h-14 items-center px-3 text-sm font-semibold text-mute">Rechercher</a>
      <a routerLink="/compte" routerLinkActive="!text-brand" class="flex min-h-14 items-center px-3 text-sm font-semibold text-mute">Mes rendez-vous</a>
      <a routerLink="/login" class="flex min-h-14 items-center px-3 text-sm font-semibold text-mute">Espace artisan</a>
    </nav>
  </div>
</header>`})
export class PublicHeader {}
