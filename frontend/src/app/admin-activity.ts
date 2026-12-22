import { Component, OnInit, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { Api, AdminActivity } from './api';

const CHANNELS:Record<string,string>={EMAIL:'E-mails',SMS:'SMS',PUSH:'Notifications'};
const ACTIONS:Record<string,string>={REGISTER:'Création du compte',LOGIN:'Connexion',FEATURE_FLAG_CHANGED:'Module modifié',TEAM_MEMBER_CREATED:'Technicien ajouté',TEAM_MEMBER_DISABLED:'Technicien désactivé',TEAM_MEMBER_ENABLED:'Technicien réactivé',ORGANIZATION_PROFILE_UPDATED:'Informations de l’entreprise modifiées',QUOTE_PDF_EXPORT:'PDF de devis téléchargé',QUOTE_STATUS_CHANGED:'Statut de devis modifié',FILE_DOWNLOAD:'Fichier téléchargé',BOOKING_ACCEPTED:'Demande acceptée',BOOKING_REFUSED:'Demande refusée',BOOKING_PROPOSED:'Autre créneau proposé'};

@Component({selector:'app-admin-activity',standalone:true,imports:[DatePipe],template:`
@if(data();as d){
  <section class="panel space-y-2"><h2 class="text-lg font-semibold">Services du serveur</h2>
    <p>E-mail : {{d.emailConfigured?'configuré':'non configuré'}} · SMS : {{d.smsConfigured?'configuré':'non configuré'}}</p>
    <p>Google Agenda : {{d.googleConfigured?'configuré':'non configuré'}} · Outlook : {{d.microsoftConfigured?'configuré':'non configuré'}}</p>
    @for(x of d.deliveries;track x.channel){<p class="text-sm text-mute">{{channels[x.channel]}} : {{x.sent}} envoyé(s), {{x.waiting}} en attente, {{x.failed}} en échec</p>}
  </section>
  <section class="panel space-y-3"><h2 class="text-lg font-semibold">Avis reçus</h2>
    @for(r of d.reviews;track r.at){<div><p class="font-semibold">{{r.author}} · {{r.rating}}/5 · {{r.at|date:'dd/MM/yyyy'}}</p>@if(r.comment){<p class="text-sm">{{r.comment}}</p>}</div>}@empty{<p class="text-mute">Aucun avis.</p>}
  </section>
  <section class="panel space-y-2"><h2 class="text-lg font-semibold">Journal d’activité</h2>
    @for(e of d.journal;track $index){<p class="text-sm">{{e.at|date:'dd/MM HH:mm'}} · {{actions[e.action]||e.action}}@if(e.actor){ · {{e.actor}}}</p>}
  </section>
}`})
export class AdminActivityPanel implements OnInit {
  private api=inject(Api);data=signal<AdminActivity|null>(null);channels=CHANNELS;actions=ACTIONS;
  ngOnInit(){this.api.adminActivity().subscribe({next:d=>this.data.set(d)});}
}
