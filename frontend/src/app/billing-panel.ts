import { Component, OnInit, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { ActivatedRoute } from '@angular/router';
import { Api, Billing } from './api';

const STATUS:Record<string,string>={active:'Actif',trialing:'Période d’essai',past_due:'Paiement en retard',unpaid:'Impayé',canceled:'Résilié',incomplete:'Paiement à finaliser',incomplete_expired:'Paiement abandonné',paused:'En pause'};

@Component({selector:'app-billing-panel',standalone:true,imports:[DatePipe],template:`
@if(data();as b){<section class="panel space-y-3"><h2 class="text-lg font-semibold">Abonnement ProPilote</h2>
  @if(returned==='success'){<p role="status" class="text-sm">Merci. La confirmation du paiement peut prendre quelques instants : actualisez la page.</p>}
  @if(returned==='cancel'){<p role="status" class="text-sm">Paiement abandonné, rien n’a été débité.</p>}
  <p>État : <span class="font-semibold">{{b.status?(labels[b.status]||b.status):'Aucun abonnement'}}</span>@if(b.periodEnd){ · période en cours jusqu’au {{b.periodEnd|date:'dd/MM/yyyy'}}}</p>
  @if(!b.configured){<p class="text-sm text-mute">Le paiement en ligne n’est pas encore configuré sur ce serveur.</p>}
  @else{
    @if(running(b)){<button type="button" class="primary" (click)="open('portal')" [disabled]="busy()">Gérer l’abonnement et les factures</button>}
    @else{<button type="button" class="primary" (click)="open('checkout')" [disabled]="busy()">S’abonner</button>
      @if(b.manageable){<button type="button" class="secondary" (click)="open('portal')" [disabled]="busy()">Voir les factures</button>}}
    <p class="text-sm text-mute">Le tarif s’affiche avant paiement, sur la page sécurisée de Stripe.</p>
  }
  @if(error()){<p role="alert" class="text-sm text-danger">{{error()}}</p>}
</section>}`})
export class BillingPanel implements OnInit {
  private api=inject(Api);
  returned=inject(ActivatedRoute).snapshot.queryParamMap.get('billing');
  data=signal<Billing|null>(null);busy=signal(false);error=signal('');labels=STATUS;
  ngOnInit(){this.api.billing().subscribe({next:b=>this.data.set(b)});}
  running(b:Billing){return !!b.status&&!['canceled','incomplete_expired'].includes(b.status);}
  open(page:'checkout'|'portal'){this.busy.set(true);this.error.set('');this.api.billingRedirect(page).subscribe({next:r=>location.assign(r.url),error:()=>{this.busy.set(false);this.error.set('Le service de paiement ne répond pas. Réessayez plus tard.');}});}
}
