import { Component, OnInit, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Booking, BookingApi, STATUS_LABELS, formatWhen } from './booking-api';
import { ItineraryLinks } from './itinerary-links';

@Component({standalone:true,imports:[RouterLink,ItineraryLinks],template:`
<main class="mx-auto max-w-3xl space-y-5 p-4">
  <div><h1 class="text-2xl font-bold text-ink">Demandes en ligne</h1><p class="text-sm text-mute">Rendez-vous demandés par des particuliers</p></div>
  @if(error()){<p role="alert" class="text-sm text-danger">{{error()}}</p>}
  @for(b of rows();track b.id){<article class="panel space-y-3">
    <div class="flex justify-between gap-3"><strong>{{when(b.startsAt)}}</strong><strong class="text-brand">{{labels[b.status]}}</strong></div>
    <div><div class="font-semibold">{{b.name}}</div><div class="text-sm text-mute">@if(b.address){{{b.address}}, }{{b.postcode}} {{b.city}}</div>@if(b.accessNotes){<div class="text-sm text-mute">{{b.accessNotes}}</div>}@if(b.phone){<div class="text-sm text-mute">{{b.phone}} · {{b.email}}</div>}<p>{{b.description}}</p></div>
    @if(b.status==='PENDING'){
      <p class="text-sm text-mute">Répondre avant {{when(b.expiresAt)}}. Adresse exacte et téléphone visibles après acceptation.</p>
      <button type="button" class="primary" [disabled]="busy()" (click)="answer(b,'accept')">Accepter</button>
      <button type="button" class="secondary !text-danger" [disabled]="busy()" (click)="answer(b,'refuse')">{{refusing()===b.id?'Confirmer le refus':'Refuser'}}</button>
    }
    @if(b.status==='ACCEPTED'){
      <app-itinerary-links [address]="b.address+', '+b.postcode+' '+b.city" />
      <div class="grid grid-cols-3 gap-2"><a class="secondary flex items-center justify-center" [href]="'tel:'+b.phone">Appeler</a><a class="secondary flex items-center justify-center" [href]="'sms:'+b.phone">SMS</a><a class="secondary flex items-center justify-center" [href]="whatsapp(b)" target="_blank" rel="noopener noreferrer">WhatsApp</a></div>
    }
  </article>}
  @if(rows().length===0){<p class="panel text-mute">Aucune demande pour le moment.</p>}
  <a routerLink="/availability" class="secondary flex items-center justify-center">Mes disponibilités et mon lien</a>
</main>`})
export class BookingsPage implements OnInit {
  private api=inject(BookingApi);
  rows=signal<Booking[]>([]);error=signal('');busy=signal(false);refusing=signal('');
  labels=STATUS_LABELS;when=formatWhen;
  ngOnInit(){this.reload();}
  reload(){this.api.bookings().subscribe({next:r=>this.rows.set(r),error:()=>this.error.set('Chargement impossible.')});}
  answer(b:Booking,action:'accept'|'refuse'){
    if(action==='refuse'&&this.refusing()!==b.id){this.refusing.set(b.id);return;}
    this.busy.set(true);this.error.set('');
    this.api.answer(b.id,action).subscribe({next:()=>{this.busy.set(false);this.refusing.set('');this.reload();},error:e=>{this.busy.set(false);this.error.set(e.error?.detail||'Action impossible.');this.reload();}});
  }
  // wa.me attend le format international : un numéro français commençant par 0 devient 33….
  whatsapp(b:Booking){const digits=(b.phone??'').replace(/\D/g,'').replace(/^00/,'').replace(/^0/,'33');return `https://wa.me/${digits}?text=${encodeURIComponent('Bonjour, je suis en route pour notre rendez-vous.')}`;}
}
