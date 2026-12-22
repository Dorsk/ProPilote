import { Component, OnInit, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule } from '@angular/forms';
import { ActivatedRoute } from '@angular/router';
import { Alerts, BookingApi } from './booking-api';
import { Api } from './api';

const NAMES={google:'Google Agenda',microsoft:'Outlook'};

@Component({standalone:true,imports:[ReactiveFormsModule],template:`
<main class="mx-auto max-w-3xl space-y-5 p-4">
  <div><h1 class="text-2xl font-bold text-ink">Alertes et agendas</h1><p class="text-sm text-mute">Comment être prévenu d’une demande</p></div>
  @if(api.session()?.role!=='OWNER'){<p class="panel text-mute">Ces réglages sont réservés au propriétaire.</p>}
  @if(error()){<p role="alert" class="text-sm text-danger">{{error()}}</p>}
  @if(message()){<p role="status" class="text-sm">{{message()}}</p>}
  @if(data();as d){
    <form class="panel space-y-3" [formGroup]="form" (ngSubmit)="save()">
      <h2 class="text-lg font-semibold">Canaux</h2>
      <label class="flex min-h-14 items-center gap-3"><input type="checkbox" formControlName="email">E-mail avec invitation de calendrier</label>
      @if(!d.emailConfigured){<p class="text-sm text-danger">Envoi d’e-mails non configuré sur le serveur : les messages restent en attente.</p>}
      <label class="flex min-h-14 items-center gap-3"><input type="checkbox" formControlName="push">Notification sur cet appareil</label>
      <button type="button" class="secondary" (click)="enablePush()">Activer les notifications sur cet appareil</button>
      <label class="flex min-h-14 items-center gap-3"><input type="checkbox" formControlName="sms">SMS pour moi (payant à l’envoi)</label>
      <label class="block text-sm font-semibold">Mon numéro pour les SMS<input class="field mt-2" type="tel" formControlName="smsPhone"></label>
      <label class="flex min-h-14 items-center gap-3"><input type="checkbox" formControlName="clientSms">SMS de confirmation et de rappel aux clients (payant)</label>
      @if(!d.smsConfigured){<p class="text-sm text-mute">Le service SMS n’est pas configuré sur le serveur.</p>}
      <button class="primary">Enregistrer</button>
      <button type="button" class="secondary" (click)="test()">Envoyer une alerte de test</button>
    </form>
    <section class="panel space-y-3">
      <h2 class="text-lg font-semibold">Agendas connectés</h2>
      <p class="text-sm text-mute">Vos heures occupées ne sont plus proposées aux clients, et les rendez-vous confirmés s’ajoutent à votre agenda.</p>
      @for(c of d.calendars;track c.provider){<div class="space-y-2"><p class="font-semibold">{{names[c.provider]}} · {{c.connected?'Connecté':c.configured?'Non connecté':'Non configuré sur le serveur'}}</p>@if(c.error){<p class="text-sm text-danger">{{c.error}}</p>}@if(c.configured){<button type="button" class="secondary" (click)="connect(c.provider)">{{c.connected?'Reconnecter':'Connecter'}}</button>}@if(c.connected){<button type="button" class="secondary !text-danger" (click)="disconnect(c.provider)">Déconnecter</button>}</div>}
    </section>
    <section class="panel space-y-3">
      <h2 class="text-lg font-semibold">Lien d’abonnement</h2>
      <p class="text-sm text-mute">Pour Apple Calendrier, Google ou Outlook, en lecture seule. Toute personne qui a ce lien voit vos rendez-vous.</p>
      @if(d.feedUrl){<p class="break-all text-sm">{{d.feedUrl}}</p><button type="button" class="secondary" (click)="copy(d.feedUrl)">Copier le lien</button>}
      <button type="button" class="secondary" (click)="newFeed()">{{d.feedUrl?'Remplacer le lien (coupe l’ancien)':'Créer le lien'}}</button>
    </section>
  }
</main>`})
export class AlertsPage implements OnInit {
  api=inject(Api);private bookings=inject(BookingApi);private fb=inject(FormBuilder);private route=inject(ActivatedRoute);
  names=NAMES;data=signal<Alerts|null>(null);error=signal('');message=signal('');
  form=this.fb.nonNullable.group({email:[true],push:[true],sms:[false],clientSms:[false],smsPhone:['']});
  ngOnInit(){
    const result=this.route.snapshot.queryParamMap.get('calendar');
    if(result==='connected')this.message.set('Agenda connecté.');if(result==='error')this.error.set('La connexion de l’agenda a échoué.');
    if(this.api.session()?.role==='OWNER')this.bookings.alerts().subscribe({next:d=>this.show(d),error:()=>this.error.set('Chargement impossible.')});
  }
  private show(d:Alerts){this.data.set(d);this.form.setValue({...d.preferences,smsPhone:d.preferences.smsPhone??''});}
  private fail=(e:{error?:{detail?:string}})=>this.error.set(e.error?.detail||'Action impossible.');
  private clear(){this.error.set('');this.message.set('');}
  save(){this.clear();this.bookings.saveAlerts(this.form.getRawValue()).subscribe({next:d=>{this.show(d);this.message.set('Réglages enregistrés.');},error:this.fail});}
  test(){this.clear();this.bookings.testAlert().subscribe({next:()=>this.message.set('Alerte mise en file d’envoi.'),error:this.fail});}
  async enablePush(){
    this.clear();
    if(!('serviceWorker' in navigator)||!('PushManager' in window)){this.error.set('Ce navigateur ne gère pas les notifications. Sur iPhone, ajoutez d’abord l’application à l’écran d’accueil.');return;}
    try{
      if(await Notification.requestPermission()!=='granted'){this.error.set('Les notifications sont refusées dans les réglages du navigateur.');return;}
      await navigator.serviceWorker.register('/sw.js');
      const registration=await navigator.serviceWorker.ready;
      const key=this.data()!.pushPublicKey.replace(/-/g,'+').replace(/_/g,'/');
      const subscription=await registration.pushManager.subscribe({userVisibleOnly:true,applicationServerKey:Uint8Array.from(atob(key+'='.repeat((4-key.length%4)%4)),c=>c.charCodeAt(0))});
      this.bookings.subscribePush(subscription.endpoint).subscribe({next:()=>this.message.set('Notifications activées sur cet appareil.'),error:this.fail});
    }catch{this.error.set('Activation impossible sur cet appareil.');}
  }
  connect(provider:string){this.clear();this.bookings.connectCalendar(provider).subscribe({next:r=>location.assign(r.url),error:this.fail});}
  disconnect(provider:string){this.clear();this.bookings.disconnectCalendar(provider).subscribe({next:d=>this.show(d),error:this.fail});}
  newFeed(){this.clear();this.bookings.newFeed().subscribe({next:d=>this.show(d),error:this.fail});}
  copy(url:string){navigator.clipboard.writeText(url).then(()=>this.message.set('Lien copié.'));}
}
