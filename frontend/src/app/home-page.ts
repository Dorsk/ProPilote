import { Component } from '@angular/core';
import { RouterLink } from '@angular/router';

@Component({standalone:true,imports:[RouterLink],template:`
<header class="sticky top-0 z-20 border-b border-line bg-card/95 backdrop-blur">
  <div class="mx-auto flex max-w-6xl items-center justify-between gap-3 px-4 py-2">
    <a routerLink="/" class="flex min-h-12 items-center gap-2 text-lg font-bold text-ink"><img src="/icon-192.png" alt="" class="h-8 w-8 rounded-lg">ProPilote</a>
    <nav aria-label="Sections" class="hidden gap-6 text-sm font-semibold text-mute lg:flex">
      <a routerLink="/" fragment="particuliers" class="hover:text-brand">Particuliers</a>
      <a routerLink="/" fragment="artisans" class="hover:text-brand">Artisans</a>
      <a routerLink="/" fragment="questions" class="hover:text-brand">Questions</a>
    </nav>
    <div class="hidden items-center gap-2 sm:flex">
      <span class="text-sm text-mute">Se connecter :</span>
      <a routerLink="/compte" class="flex min-h-12 items-center rounded-xl border border-line px-4 text-sm font-semibold text-ink hover:border-brand">Particulier</a>
      <a routerLink="/login" class="flex min-h-12 items-center rounded-xl bg-brand px-4 text-sm font-semibold text-white hover:bg-brand-ink">Professionnel</a>
    </div>
    <details class="relative sm:hidden">
      <summary class="flex min-h-12 cursor-pointer list-none items-center rounded-xl bg-brand px-4 text-sm font-semibold text-white">Se connecter</summary>
      <div class="absolute right-0 mt-2 w-56 space-y-2 rounded-2xl border border-line bg-card p-2 shadow-xl">
        <a routerLink="/compte" class="mobile-sheet-link">Particulier</a>
        <a routerLink="/login" class="mobile-sheet-link">Professionnel</a>
      </div>
    </details>
  </div>
</header>

<main>
  <section class="bg-gradient-to-b from-card to-bg">
    <div class="mx-auto grid max-w-6xl items-center gap-10 px-4 py-12 lg:grid-cols-2 lg:py-20">
      <div class="space-y-6">
        <p class="inline-block rounded-full bg-brand/10 px-3 py-1 text-sm font-semibold text-brand">Particuliers et artisans, au même endroit</p>
        <h1 class="text-4xl font-bold leading-tight tracking-tight text-ink lg:text-5xl">Des travaux à faire ? <span class="text-brand">Prenez rendez-vous</span> en ligne.</h1>
        <p class="text-lg text-mute">ProPilote vous montre les artisans qui interviennent chez vous et leurs créneaux libres. Côté professionnel, il réunit les réservations, les devis et les chantiers dans le même outil, depuis le téléphone.</p>
        <div class="flex flex-col gap-3 sm:flex-row">
          <a routerLink="/recherche" class="flex min-h-14 items-center justify-center rounded-2xl bg-brand px-6 font-semibold text-white hover:bg-brand-ink">Trouver un artisan</a>
          <a routerLink="/register" class="flex min-h-14 items-center justify-center rounded-2xl border border-line bg-card px-6 font-semibold text-brand hover:border-brand">Je suis artisan</a>
        </div>
        <p class="text-sm text-mute">Rendez-vous possible sans créer de compte.</p>
      </div>
      <figure aria-label="Exemple de réservation" class="mx-auto w-full max-w-sm space-y-3">
        <div class="space-y-4 rounded-3xl border border-line bg-card p-5 shadow-xl">
          <div class="flex items-center gap-3">
            <span class="flex h-12 w-12 items-center justify-center rounded-full bg-brand/10 font-bold text-brand">AM</span>
            <span><strong class="block">Atelier Martin</strong><span class="text-sm text-mute">Plombier · à 3 km</span></span>
          </div>
          <p class="text-sm font-semibold">Jeudi 14 janvier</p>
          <div class="grid grid-cols-3 gap-2 text-center text-sm font-semibold">
            <span class="rounded-xl border border-line py-3 text-mute">09:00</span>
            <span class="rounded-xl bg-brand py-3 text-white">14:00</span>
            <span class="rounded-xl border border-line py-3 text-mute">16:00</span>
          </div>
          <span class="flex min-h-12 items-center justify-center rounded-2xl bg-ink text-sm font-semibold text-white">Demander ce créneau</span>
        </div>
        <figcaption class="text-center text-xs text-mute">Exemple d’illustration</figcaption>
      </figure>
    </div>
  </section>

  <section class="mx-auto max-w-6xl px-4 py-8">
    <h2 class="text-center text-sm font-semibold uppercase tracking-wide text-mute">De quel artisan avez-vous besoin ?</h2>
    <ul class="mt-4 flex flex-wrap justify-center gap-2">
      @for(t of trades;track t){<li><a routerLink="/recherche" [queryParams]="{metier:t}" class="flex min-h-12 items-center rounded-full border border-line bg-card px-4 text-sm font-semibold text-ink hover:border-brand hover:text-brand">{{t}}</a></li>}
    </ul>
  </section>

  <section id="particuliers" class="mx-auto max-w-6xl scroll-mt-20 space-y-8 px-4 py-12">
    <div class="space-y-2 text-center">
      <h2 class="text-3xl font-bold text-ink">Un rendez-vous en trois étapes</h2>
      <p class="text-mute">Pour les particuliers : plus besoin d’appeler dix numéros.</p>
    </div>
    <ol class="grid gap-4 lg:grid-cols-3">
      @for(s of steps;track s.title){<li class="panel space-y-3 !p-6"><span class="flex h-10 w-10 items-center justify-center rounded-full bg-brand font-bold text-white">{{$index+1}}</span><h3 class="text-lg font-semibold">{{s.title}}</h3><p class="text-mute">{{s.text}}</p></li>}
    </ol>
  </section>

  <section id="artisans" class="scroll-mt-16 bg-ink py-16 text-white">
    <div class="mx-auto max-w-6xl space-y-8 px-4">
      <div class="max-w-2xl space-y-3">
        <p class="text-sm font-semibold uppercase tracking-wide text-brand-soft">Pour les artisans</p>
        <h2 class="text-3xl font-bold">Moins de paperasse, plus de temps sur le chantier</h2>
        <p class="text-white/70">Un espace pensé pour le téléphone : la demande arrive, vous l’acceptez, le client et le rendez-vous sont créés.</p>
      </div>
      <ul class="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
        @for(f of features;track f.title){<li class="space-y-2 rounded-2xl border border-white/10 bg-white/5 p-6"><h3 class="text-lg font-semibold">{{f.title}}</h3><p class="text-sm text-white/70">{{f.text}}</p></li>}
      </ul>
      <a routerLink="/register" class="inline-flex min-h-14 items-center rounded-2xl bg-brand px-6 font-semibold text-white hover:bg-brand-ink">Créer mon espace professionnel</a>
    </div>
  </section>

  <section id="questions" class="mx-auto max-w-3xl scroll-mt-20 space-y-4 px-4 py-16">
    <h2 class="text-center text-3xl font-bold text-ink">Questions fréquentes</h2>
    @for(q of questions;track q.q){<details class="panel"><summary class="flex min-h-12 cursor-pointer items-center font-semibold">{{q.q}}</summary><p class="pt-2 text-mute">{{q.a}}</p></details>}
  </section>
</main>

<footer class="border-t border-line bg-card">
  <div class="mx-auto flex max-w-6xl flex-wrap items-center justify-between gap-3 px-4 py-6 text-sm text-mute">
    <span><strong class="text-ink">ProPilote</strong> · Vente et chantier</span>
    <nav aria-label="Liens de bas de page" class="flex flex-wrap gap-x-5">
      <a routerLink="/recherche" class="flex min-h-12 items-center">Trouver un artisan</a>
      <a routerLink="/compte" class="flex min-h-12 items-center">Mes rendez-vous</a>
      <a routerLink="/login" class="flex min-h-12 items-center">Espace professionnel</a>
    </nav>
  </div>
</footer>`})
export class HomePage {
  trades=['Plombier','Électricien','Maçon','Charpentier','Couvreur','Peintre','Chauffagiste','Menuisier','Carreleur','Serrurier','Plaquiste','Paysagiste'];
  steps=[
    {title:'Cherchez',text:'Choisissez un métier, votre adresse et le jour qui vous arrange.'},
    {title:'Prenez rendez-vous',text:'Prenez un créneau libre, décrivez le problème et ajoutez des photos.'},
    {title:'Suivez',text:'L’artisan confirme. Vous pouvez déplacer ou annuler, puis laisser un avis après la visite.'},
  ];
  features=[
    {title:'Réservation en ligne',text:'Publiez vos plages horaires et partagez votre page : les clients demandent un créneau, vous décidez.'},
    {title:'Devis en PDF',text:'Rédigez ou dictez vos lignes, la TVA et les totaux se calculent. Votre logo figure sur le document.'},
    {title:'Planning et itinéraires',text:'Vos visites au même endroit, avec l’adresse ouverte dans Waze ou Google Maps.'},
    {title:'Clients et chantiers',text:'Retrouvez les coordonnées, les travaux et les tickets de matériaux de chaque chantier.'},
    {title:'PV de réception',text:'Liste de contrôle, photos et signature du client directement sur le téléphone.'},
    {title:'Suivi et stock',text:'Devis en attente, paiements à relancer et stock bas visibles depuis le tableau de bord.'},
  ];
  questions=[
    {q:'Faut-il un compte pour réserver ?',a:'Non. Le compte particulier est facultatif : il sert à retrouver les rendez-vous pris en étant connecté.'},
    {q:'Mon rendez-vous est-il confirmé tout de suite ?',a:'C’est l’artisan qui confirme. Sans réponse sous 24 heures, la demande expire et vous pouvez en choisir un autre.'},
    {q:'Qui voit mon adresse et mon téléphone ?',a:'L’artisan n’y a accès qu’après avoir accepté votre demande.'},
    {q:'Je suis artisan, comment apparaître dans la recherche ?',a:'Créez votre espace, renseignez vos disponibilités et votre zone d’intervention, puis activez l’inscription à l’annuaire.'},
  ];
}
