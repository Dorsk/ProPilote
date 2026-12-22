import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { RouterLink } from '@angular/router';
import { Api, Dashboard } from './api';

const STEPS:Record<string,{label:string;link:string;tab?:string}>={
  COMPANY:{label:'Renseigner le SIRET et l’adresse de l’entreprise',link:'/settings'},
  LOGO:{label:'Ajouter votre logo sur les devis',link:'/settings'},
  QUOTE:{label:'Créer un premier devis',link:'/quotes/new'},
  PLANNING:{label:'Activer le module Planning',link:'/settings',tab:'modules'},
  BOOKING:{label:'Publier vos créneaux et partager votre lien de réservation',link:'/availability'}};
interface Card {value:string;label:string;link:string;urgent:boolean}

@Component({standalone:true,imports:[RouterLink,DatePipe],template:`
<main class="p-4 max-w-4xl mx-auto space-y-5">
  <div><h1 class="text-2xl font-bold text-ink">Tableau de bord</h1><p class="text-sm text-mute">Ce qui demande votre attention</p></div>
  @if(error()){<p role="alert" class="text-sm text-danger">{{error()}}</p>}
  @if(data();as d){
    @if(remaining()){<section class="panel space-y-2"><h2 class="text-lg font-semibold">Pour bien démarrer · {{d.setup.length-remaining()}}/{{d.setup.length}}</h2>
      @for(s of d.setup;track s.code){
        @if(s.done){<p class="flex min-h-10 items-center gap-3 text-sm text-mute"><span aria-hidden="true">✓</span><span><span class="sr-only">Fait : </span>{{steps[s.code].label}}</span></p>}
        @else{<a [routerLink]="steps[s.code].link" [queryParams]="steps[s.code].tab?{tab:steps[s.code].tab}:null" class="flex min-h-14 items-center gap-3 rounded-2xl border border-line px-4 font-semibold text-brand"><span aria-hidden="true">○</span>{{steps[s.code].label}}</a>}
      }
    </section>}
    <div class="grid gap-3 sm:grid-cols-2">
      @for(c of cards();track c.label){<a [routerLink]="c.link" class="panel block" [class.border-brand]="c.urgent"><p class="text-3xl font-bold" [class]="c.urgent?'text-brand':'text-ink'">{{c.value}}</p><p class="text-sm text-mute">{{c.label}}</p></a>}
    </div>
    @if(d.visits){<section class="panel space-y-2"><h2 class="text-lg font-semibold">Prochains rendez-vous</h2>
      @for(v of d.visits;track $index){<p class="border-b border-line pb-2 last:border-0"><span class="font-semibold">{{v.startsAt|date:"dd/MM 'à' HH:mm"}}</span> · {{v.customer}}@if(v.place){<span class="block text-sm text-mute">{{v.place}}</span>}</p>}
      @empty{<p class="text-mute">Aucun rendez-vous à venir.</p>}
    </section>}
  } @else if(!error()){<p class="panel text-mute">Chargement…</p>}
  @if(api.flags()['QUOTES']){<a routerLink="/quotes/new" class="primary flex items-center justify-center">Nouveau devis</a>}
</main>`})
export class DashboardPage implements OnInit {
  api=inject(Api);
  data=signal<Dashboard|null>(null);error=signal('');steps=STEPS;
  remaining=computed(()=>this.data()?.setup.filter(s=>!s.done).length??0);
  cards=computed(()=>{
    const d=this.data();if(!d)return [];
    const money=(v:number)=>new Intl.NumberFormat('fr-FR',{style:'currency',currency:'EUR',maximumFractionDigits:0}).format(v);
    const cards:Card[]=[];
    const add=(value:number|null,label:string,link:string,urgent=false)=>{if(value!==null)cards.push({value:String(value),label,link,urgent:urgent&&value>0});};
    add(d.pendingBookings,'Demandes de rendez-vous à traiter','/bookings',true);
    add(d.draftQuotes,'Devis en brouillon','/quotes');
    if(d.sentQuotes)add(d.sentQuotes.count,'Devis en attente de réponse · '+money(d.sentQuotes.total),'/quotes');
    if(d.unpaid)add(d.unpaid.count,'Impayés échus · '+money(d.unpaid.total),'/reminders',true);
    add(d.followUpsDue,'Relances de devis à faire','/reminders',true);
    add(d.lowStock,'Articles en stock bas','/inventory',true);
    return cards;
  });
  ngOnInit(){this.api.dashboard().subscribe({next:d=>this.data.set(d),error:()=>this.error.set('Impossible de charger le tableau de bord.')});}
}
