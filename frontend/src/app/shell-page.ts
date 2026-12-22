import { Component, HostListener, inject, signal } from '@angular/core';
import { NavigationEnd, Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { Api } from './api';
import { filter } from 'rxjs';

@Component({standalone:true,imports:[RouterOutlet,RouterLink,RouterLinkActive],template:`
<div class="min-h-dvh lg:flex">
  <aside class="hidden lg:flex lg:w-64 lg:shrink-0 lg:flex-col lg:border-r lg:border-line lg:bg-card lg:p-5 lg:sticky lg:top-0 lg:h-dvh">
    <div class="text-xl font-bold text-brand mb-5">ProPilote</div>
    <nav aria-label="Navigation principale" class="flex flex-col gap-1 overflow-y-auto">
      <a routerLink="/dashboard" routerLinkActive="bg-bg !text-brand" class="min-h-14 rounded-2xl p-4 text-ink">Tableau de bord</a>
      <a routerLink="/customers" routerLinkActive="bg-bg !text-brand" class="min-h-14 rounded-2xl p-4 text-ink">Clients</a>
      <a routerLink="/jobs" routerLinkActive="bg-bg !text-brand" class="min-h-14 rounded-2xl p-4 text-ink">Chantiers</a>
      @if(api.flags()['QUOTES']){<a routerLink="/quotes" routerLinkActive="bg-bg !text-brand" class="min-h-14 rounded-2xl p-4 text-ink">Devis</a>}
      @if(api.flags()['PRE_DIAGNOSTICS']){<a routerLink="/pre-diagnostics" routerLinkActive="bg-bg !text-brand" class="min-h-14 rounded-2xl p-4 text-ink">Pré-diagnostics</a>}
      @if(api.flags()['APPOINTMENTS']){<a routerLink="/appointments" routerLinkActive="bg-bg !text-brand" class="min-h-14 rounded-2xl p-4 text-ink">Planning</a>}
      @if(api.flags()['APPOINTMENTS']){<a routerLink="/bookings" routerLinkActive="bg-bg !text-brand" class="min-h-14 rounded-2xl p-4 text-ink">Demandes en ligne</a><a routerLink="/availability" routerLinkActive="bg-bg !text-brand" class="min-h-14 rounded-2xl p-4 text-ink">Disponibilités</a><a routerLink="/alerts" routerLinkActive="bg-bg !text-brand" class="min-h-14 rounded-2xl p-4 text-ink">Alertes et agendas</a>}
      @if(api.flags()['INVENTORY']){<a routerLink="/inventory" routerLinkActive="bg-bg !text-brand" class="min-h-14 rounded-2xl p-4 text-ink">Stock</a>}
      @if(api.flags()['MATERIAL_RECEIPTS']){<a routerLink="/receipts" routerLinkActive="bg-bg !text-brand" class="min-h-14 rounded-2xl p-4 text-ink">Tickets matériaux</a>}
      @if(api.flags()['DOCUMENT_SUMMARIES']){<a routerLink="/documents" routerLinkActive="bg-bg !text-brand" class="min-h-14 rounded-2xl p-4 text-ink">Dossiers et CCTP</a>}
      @if(api.flags()['HANDOVER_REPORTS']){<a routerLink="/handovers" routerLinkActive="bg-bg !text-brand" class="min-h-14 rounded-2xl p-4 text-ink">PV de réception</a>}
      @if(hasReminders()){<a routerLink="/reminders" routerLinkActive="bg-bg !text-brand" class="min-h-14 rounded-2xl p-4 text-ink">Rappels</a>}
      @if(api.flags()['MISSED_CALLS']){<a routerLink="/missed-calls" routerLinkActive="bg-bg !text-brand" class="min-h-14 rounded-2xl p-4 text-ink">Appels manqués</a>}
      @if(api.session()?.role==='OWNER'){<a routerLink="/settings" routerLinkActive="bg-bg !text-brand" class="min-h-14 rounded-2xl p-4 text-ink">Administration</a>}
    </nav>
    <button class="secondary mt-auto shrink-0" (click)="api.logout()">Déconnexion</button>
  </aside>

  <div class="min-w-0 flex-1 pb-[calc(6rem+env(safe-area-inset-bottom))] lg:pb-0">
    <header class="sticky top-0 z-10 flex min-h-14 items-center justify-between border-b border-line bg-card px-4 pt-[env(safe-area-inset-top)] lg:hidden">
      <span class="font-bold text-brand text-lg">ProPilote</span>
      <button type="button" class="flex min-h-14 items-center gap-2 text-brand font-semibold" (click)="openMenu()" aria-label="Ouvrir le menu complet" [attr.aria-expanded]="menuOpen()">
        <svg aria-hidden="true" class="h-6 w-6" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><path d="M4 6h16M4 12h16M4 18h16"/></svg><span>Menu</span>
      </button>
    </header>
    <router-outlet />
  </div>

  @if(quickActionVisible()){<button type="button" class="fixed bottom-[calc(5rem+env(safe-area-inset-bottom))] right-4 z-30 flex h-14 w-14 items-center justify-center rounded-full bg-brand text-white active:bg-brand-ink lg:hidden" (click)="openActions()" aria-label="Ouvrir les actions rapides" [attr.aria-expanded]="actionsOpen()">
    <svg aria-hidden="true" class="h-7 w-7" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.5"><path d="M12 4v16M4 12h16"/></svg>
  </button>}
  <nav aria-label="Navigation mobile" class="fixed bottom-0 inset-x-0 z-20 flex justify-around border-t border-line bg-card pb-[env(safe-area-inset-bottom)] lg:hidden">
    <a routerLink="/dashboard" routerLinkActive="!text-brand" [routerLinkActiveOptions]="{exact:true}" class="flex min-h-14 min-w-14 flex-col items-center justify-center gap-0.5 px-2 text-mute" aria-label="Accueil">
      <svg aria-hidden="true" class="h-6 w-6" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><path d="m3 10 9-7 9 7v10H3zM9 20v-7h6v7"/></svg><span class="hidden text-xs font-semibold sm:block">Accueil</span>
    </a>
    <a routerLink="/quotes" routerLinkActive="!text-brand" class="flex min-h-14 min-w-14 flex-col items-center justify-center gap-0.5 px-2 text-mute" aria-label="Devis">
      <svg aria-hidden="true" class="h-6 w-6" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><path d="M6 3h9l3 3v15H6zM9 10h6M9 14h6M9 18h4"/></svg><span class="hidden text-xs font-semibold sm:block">Devis</span>
    </a>
    <a routerLink="/jobs" routerLinkActive="!text-brand" class="flex min-h-14 min-w-14 flex-col items-center justify-center gap-0.5 px-2 text-mute" aria-label="Chantiers">
      <svg aria-hidden="true" class="h-6 w-6" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><path d="M3 8h18v12H3zM8 8V5a2 2 0 0 1 2-2h4a2 2 0 0 1 2 2v3M3 13h18"/></svg><span class="hidden text-xs font-semibold sm:block">Chantiers</span>
    </a>
    <button type="button" class="flex min-h-14 min-w-14 flex-col items-center justify-center gap-0.5 px-2 text-mute" (click)="openMenu()" aria-label="Toutes les rubriques">
      <svg aria-hidden="true" class="h-6 w-6" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><path d="M4 6h16M4 12h16M4 18h16"/></svg><span class="hidden text-xs font-semibold sm:block">Menu</span>
    </button>
  </nav>

  @if(menuOpen() || actionsOpen()){
    <div class="fixed inset-0 z-40 bg-ink/40 lg:hidden" (click)="closeSheets()"></div>
    <section role="dialog" aria-modal="true" [attr.aria-label]="menuOpen()?'Toutes les rubriques':'Actions rapides'" class="fixed inset-x-0 bottom-0 z-50 max-h-[85dvh] overflow-y-auto rounded-t-2xl border border-line bg-card p-4 pb-[calc(1rem+env(safe-area-inset-bottom))] lg:hidden">
      <div class="mb-3 flex items-center justify-between"><h2 class="text-xl font-bold text-ink">{{menuOpen()?'Toutes les rubriques':'Actions rapides'}}</h2><button class="min-h-14 min-w-14 rounded-2xl text-brand font-semibold" (click)="closeSheets()" aria-label="Fermer">Fermer</button></div>
      <div class="grid gap-2">
        @if(menuOpen()){
          <a routerLink="/customers" (click)="closeSheets()" class="mobile-sheet-link">Clients</a>
          <a routerLink="/jobs" (click)="closeSheets()" class="mobile-sheet-link">Chantiers</a>
          @if(api.flags()['QUOTES']){<a routerLink="/quotes" (click)="closeSheets()" class="mobile-sheet-link">Devis</a>}
          @if(api.flags()['PRE_DIAGNOSTICS']){<a routerLink="/pre-diagnostics" (click)="closeSheets()" class="mobile-sheet-link">Pré-diagnostics</a>}
          @if(api.flags()['APPOINTMENTS']){<a routerLink="/appointments" (click)="closeSheets()" class="mobile-sheet-link">Planning</a>}
          @if(api.flags()['APPOINTMENTS']){<a routerLink="/bookings" (click)="closeSheets()" class="mobile-sheet-link">Demandes en ligne</a><a routerLink="/availability" (click)="closeSheets()" class="mobile-sheet-link">Disponibilités</a><a routerLink="/alerts" (click)="closeSheets()" class="mobile-sheet-link">Alertes et agendas</a>}
          @if(api.flags()['INVENTORY']){<a routerLink="/inventory" (click)="closeSheets()" class="mobile-sheet-link">Stock</a>}
          @if(api.flags()['MATERIAL_RECEIPTS']){<a routerLink="/receipts" (click)="closeSheets()" class="mobile-sheet-link">Tickets matériaux</a>}
          @if(api.flags()['DOCUMENT_SUMMARIES']){<a routerLink="/documents" (click)="closeSheets()" class="mobile-sheet-link">Dossiers et CCTP</a>}
          @if(api.flags()['HANDOVER_REPORTS']){<a routerLink="/handovers" (click)="closeSheets()" class="mobile-sheet-link">PV de réception</a>}
          @if(hasReminders()){<a routerLink="/reminders" (click)="closeSheets()" class="mobile-sheet-link">Rappels</a>}
          @if(api.flags()['MISSED_CALLS']){<a routerLink="/missed-calls" (click)="closeSheets()" class="mobile-sheet-link">Appels manqués</a>}
          @if(api.session()?.role==='OWNER'){<a routerLink="/settings" (click)="closeSheets()" class="mobile-sheet-link">Administration</a>}
          <button type="button" (click)="api.logout();closeSheets()" class="mobile-sheet-link text-danger">Déconnexion</button>
        } @else {
          @if(api.flags()['QUOTES']){<a routerLink="/quotes/new" (click)="closeSheets()" class="mobile-sheet-link">Nouveau devis vocal ou texte</a>}
          @if(api.flags()['MATERIAL_RECEIPTS']){<a routerLink="/receipts" fragment="new-receipt" (click)="closeSheets()" class="mobile-sheet-link">Scanner un ticket</a>}
          @if(api.flags()['INVENTORY']){<a routerLink="/inventory" (click)="closeSheets()" class="mobile-sheet-link">Mouvement de stock</a>}
          @if(api.flags()['APPOINTMENTS']){<a routerLink="/appointments" fragment="new-appointment" (click)="closeSheets()" class="mobile-sheet-link">Nouveau rendez-vous</a>}
        }
      </div>
    </section>
  }
</div>`})
export class ShellPage {
  api=inject(Api);private router=inject(Router);menuOpen=signal(false);actionsOpen=signal(false);quickActionVisible=signal(false);
  constructor(){this.updateRoute(this.router.url);this.router.events.pipe(filter(event=>event instanceof NavigationEnd)).subscribe(event=>this.updateRoute(event.urlAfterRedirects));}
  private updateRoute(url:string){this.quickActionVisible.set(['/dashboard','/quotes','/jobs','/customers'].includes(url.split('?')[0]));this.closeSheets();}
  hasReminders(){const flags=this.api.flags();return !!(flags['FOLLOW_UPS']||flags['MAINTENANCE_REMINDERS']||flags['PAYMENT_REMINDERS']);}
  openMenu(){this.actionsOpen.set(false);this.menuOpen.set(true);}
  openActions(){this.menuOpen.set(false);this.actionsOpen.set(true);}
  closeSheets(){this.menuOpen.set(false);this.actionsOpen.set(false);}
  @HostListener('document:keydown.escape') onEscape(){this.closeSheets();}
}
