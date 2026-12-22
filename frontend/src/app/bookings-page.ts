import { Component, OnDestroy, OnInit, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Booking, BookingApi, STATUS_LABELS, Slot, formatWhen } from './booking-api';
import { ItineraryLinks } from './itinerary-links';

@Component({standalone:true,imports:[RouterLink,ItineraryLinks],template:`
<main class="mx-auto max-w-3xl space-y-5 p-4">
  <div><h1 class="text-2xl font-bold text-ink">Demandes en ligne</h1><p class="text-sm text-mute">Rendez-vous demandés par des particuliers</p></div>
  @if(error()){<p role="alert" class="text-sm text-danger">{{error()}}</p>}
  @for(b of rows();track b.id){<article class="panel space-y-3">
    <div class="flex justify-between gap-3"><strong>{{when(b.startsAt)}}</strong><strong class="text-brand">{{labels[b.status]}}</strong></div>
    <div><div class="font-semibold">{{b.name}}</div><div class="text-sm text-mute">@if(b.address){{{b.address}}, }{{b.postcode}} {{b.city}}</div>@if(b.accessNotes){<div class="text-sm text-mute">{{b.accessNotes}}</div>}@if(b.phone){<div class="text-sm text-mute">{{b.phone}} · {{b.email}}</div>}<p>{{b.description}}</p></div>
    @if(b.photoCount){<div class="flex flex-wrap gap-2">@for(i of range(b.photoCount);track i){@if(images()[b.id+'/'+i];as url){<a [href]="url" target="_blank"><img class="h-24 w-24 rounded-xl object-cover" [src]="url" alt="Photo jointe par le client"></a>}@else{<button type="button" class="min-h-14 rounded-2xl border border-line px-4 font-semibold text-brand" (click)="show(b,i)">Voir la photo {{i+1}}</button>}}</div>}
    @if(b.status==='PENDING'){
      <p class="text-sm text-mute">Répondre avant {{when(b.expiresAt)}}. Adresse exacte et téléphone visibles après acceptation.</p>
      <button type="button" class="primary" [disabled]="busy()" (click)="answer(b,'accept')">Accepter</button>
      <button type="button" class="secondary" (click)="openProposal(b)">Proposer un autre créneau</button>
      @if(proposing()===b.id){<label class="block text-sm font-semibold">Créneau libre<select class="field mt-2" #pick><option value="">Choisir</option>@for(s of slots();track s.startsAt){<option [value]="s.startsAt">{{when(s.startsAt)}}</option>}</select></label><button type="button" class="primary" [disabled]="busy()" (click)="propose(b,pick.value)">Envoyer la proposition</button>}
      <button type="button" class="secondary !text-danger" [disabled]="busy()" (click)="answer(b,'refuse')">{{refusing()===b.id?'Confirmer le refus':'Refuser'}}</button>
    }
    @if(b.status==='PROPOSED'){<p class="text-sm text-mute">En attente de la réponse du client, jusqu’au {{when(b.expiresAt)}}.</p>}
    @if(b.status==='ACCEPTED'){
      <app-itinerary-links [address]="b.address+', '+b.postcode+' '+b.city" />
      <div class="grid grid-cols-3 gap-2"><a class="secondary flex items-center justify-center" [href]="'tel:'+b.phone">Appeler</a><a class="secondary flex items-center justify-center" [href]="'sms:'+b.phone">SMS</a><a class="secondary flex items-center justify-center" [href]="whatsapp(b)" target="_blank" rel="noopener noreferrer">WhatsApp</a></div>
    }
  </article>}
  @if(rows().length===0){<p class="panel text-mute">Aucune demande pour le moment.</p>}
  <a routerLink="/availability" class="secondary flex items-center justify-center">Mes disponibilités et mon lien</a>
  <a routerLink="/alerts" class="secondary flex items-center justify-center">Mes alertes et agendas</a>
</main>`})
export class BookingsPage implements OnInit,OnDestroy {
  private api=inject(BookingApi);
  rows=signal<Booking[]>([]);slots=signal<Slot[]>([]);images=signal<Record<string,string>>({});error=signal('');busy=signal(false);refusing=signal('');proposing=signal('');
  labels=STATUS_LABELS;when=formatWhen;
  ngOnInit(){this.reload();}
  ngOnDestroy(){for(const url of Object.values(this.images()))URL.revokeObjectURL(url);}
  reload(){this.api.bookings().subscribe({next:r=>this.rows.set(r),error:()=>this.error.set('Chargement impossible.')});}
  range(count:number){return Array.from({length:count},(_,i)=>i);}
  show(b:Booking,index:number){this.api.photo(b.id,index).subscribe({next:blob=>this.images.update(all=>({...all,[b.id+'/'+index]:URL.createObjectURL(blob)})),error:()=>this.error.set('Photo indisponible.')});}
  private finish(){return {next:()=>{this.busy.set(false);this.refusing.set('');this.proposing.set('');this.reload();},error:(e:{error?:{detail?:string}})=>{this.busy.set(false);this.error.set(e.error?.detail||'Action impossible.');this.reload();}};}
  answer(b:Booking,action:'accept'|'refuse'){
    if(action==='refuse'&&this.refusing()!==b.id){this.refusing.set(b.id);return;}
    this.busy.set(true);this.error.set('');this.api.answer(b.id,action).subscribe(this.finish());
  }
  openProposal(b:Booking){this.proposing.set(b.id);this.api.ownSlots().subscribe({next:s=>this.slots.set(s),error:()=>this.error.set('Créneaux indisponibles.')});}
  propose(b:Booking,startsAt:string){if(!startsAt)return;this.busy.set(true);this.error.set('');this.api.propose(b.id,startsAt).subscribe(this.finish());}
  // wa.me attend le format international : un numéro français commençant par 0 devient 33….
  whatsapp(b:Booking){const digits=(b.phone??'').replace(/\D/g,'').replace(/^00/,'').replace(/^0/,'33');return `https://wa.me/${digits}?text=${encodeURIComponent('Bonjour, je suis en route pour notre rendez-vous.')}`;}
}
