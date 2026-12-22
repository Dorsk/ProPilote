import { Component, OnInit, inject, signal } from '@angular/core';
import { ActivatedRoute } from '@angular/router';
import { BookingApi, STATUS_LABELS, Tracking, formatWhen } from './booking-api';

@Component({standalone:true,template:`
<main class="mx-auto max-w-xl space-y-5 p-4 lg:py-8">
  <div><h1 class="text-2xl font-bold text-ink">Mon rendez-vous</h1><p class="text-sm text-mute">Gardez l’adresse de cette page pour suivre ou annuler.</p></div>
  @if(error()){<p role="alert" class="text-sm text-danger">{{error()}}</p>}
  @if(data();as r){
    <section class="panel space-y-2"><div class="flex justify-between gap-3"><strong>{{r.artisan}}</strong><strong class="text-brand">{{labels[r.status]}}</strong></div><p>{{when(r.startsAt)}}</p><p class="text-sm text-mute">{{r.address}}</p>@if(r.artisanPhone){<a class="secondary flex items-center justify-center" [href]="'tel:'+r.artisanPhone">Appeler l’artisan</a>}</section>
    @if(r.status==='PENDING'){<p class="panel text-mute">L’artisan doit confirmer. Sans réponse sous 24 heures, la demande expire.</p>}
    <button type="button" class="secondary" (click)="copy()">{{copied()?'Lien copié':'Copier le lien de suivi'}}</button>
    <button type="button" class="secondary" (click)="refresh()">Actualiser</button>
    @if(r.status==='PENDING'||r.status==='ACCEPTED'){<button type="button" class="secondary !text-danger" (click)="cancel()">{{confirming()?'Confirmer l’annulation':'Annuler le rendez-vous'}}</button>}
  }
</main>`})
export class BookingStatusPage implements OnInit {
  private api=inject(BookingApi);private route=inject(ActivatedRoute);private token='';
  data=signal<Tracking|null>(null);error=signal('');confirming=signal(false);copied=signal(false);
  labels=STATUS_LABELS;when=formatWhen;
  ngOnInit(){this.token=this.route.snapshot.paramMap.get('token')!;this.refresh();}
  refresh(){this.api.tracking(this.token).subscribe({next:r=>{this.data.set(r);this.error.set('');},error:()=>this.error.set('Rendez-vous introuvable.')});}
  copy(){navigator.clipboard.writeText(location.href).then(()=>this.copied.set(true));}
  cancel(){if(!this.confirming()){this.confirming.set(true);return;}this.api.cancel(this.token).subscribe({next:r=>{this.data.set(r);this.confirming.set(false);},error:()=>this.error.set('Annulation impossible.')});}
}
