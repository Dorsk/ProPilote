import { Component, OnInit, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { BookingApi, ClientAccount, ClientBooking, STATUS_LABELS, formatWhen } from './booking-api';
import { PublicHeader } from './public-header';

@Component({standalone:true,imports:[ReactiveFormsModule,RouterLink,PublicHeader],template:`
<app-public-header />
<main class="mx-auto max-w-2xl space-y-5 p-4 lg:py-8">
  @if(error()){<p role="alert" class="text-sm text-danger">{{error()}}</p>}
  @if(account();as a){
    <div><h1 class="text-2xl font-bold text-ink">Mes rendez-vous</h1><p class="text-sm text-mute">{{a.email}}</p></div>
    @for(b of bookings();track b.id){<a class="panel block space-y-1" [routerLink]="['/rdv',b.id]"><span class="flex justify-between gap-3"><strong>{{b.artisan}}</strong><strong class="text-brand">{{labels[b.status]}}</strong></span><span class="block">{{when(b.startsAt)}}</span><span class="block text-sm text-mute">{{b.address}}</span></a>}
    @empty{<p class="panel text-mute">Aucun rendez-vous pris avec ce compte.</p>}
    <a routerLink="/recherche" class="primary flex items-center justify-center">Chercher un artisan</a>
    <form class="panel space-y-4" [formGroup]="profile" (ngSubmit)="save()">
      <h2 class="text-lg font-semibold">Mes coordonnées</h2>
      <label class="block text-sm font-semibold">Nom<input class="field mt-2" formControlName="name"></label>
      <label class="block text-sm font-semibold">Téléphone<input class="field mt-2" type="tel" formControlName="phone"></label>
      <label class="block text-sm font-semibold">Adresse<input class="field mt-2" formControlName="address"></label>
      <div class="grid grid-cols-2 gap-3"><label class="block text-sm font-semibold">Code postal<input class="field mt-2" formControlName="postcode"></label><label class="block text-sm font-semibold">Ville<input class="field mt-2" formControlName="city"></label></div>
      @if(saved()){<p role="status" class="text-sm">Coordonnées enregistrées.</p>}
      <button class="primary">Enregistrer</button>
    </form>
    <button type="button" class="secondary" (click)="logout()">Me déconnecter</button>
    <button type="button" class="secondary !text-danger" (click)="remove()">{{confirming()?'Confirmer la suppression':'Supprimer mon compte'}}</button>
  } @else if(ready()){
    <nav aria-label="Type de compte" class="grid grid-cols-2 gap-1 rounded-2xl border border-line bg-bg p-1 text-center text-sm font-semibold"><span aria-current="page" class="flex min-h-12 items-center justify-center rounded-xl bg-card text-brand shadow-sm">Particulier</span><a routerLink="/login" class="flex min-h-12 items-center justify-center rounded-xl text-mute">Professionnel</a></nav>
    <div><h1 class="text-2xl font-bold text-ink">{{registering()?'Créer mon compte':'Connexion'}}</h1><p class="text-sm text-mute">Pour retrouver les rendez-vous pris en étant connecté.</p></div>
    <form class="panel space-y-4" [formGroup]="login" (ngSubmit)="submit()">
      @if(registering()){<label class="block text-sm font-semibold">Nom<input class="field mt-2" formControlName="name" autocomplete="name"></label>}
      <label class="block text-sm font-semibold">E-mail<input class="field mt-2" type="email" formControlName="email" autocomplete="email"></label>
      <label class="block text-sm font-semibold">Mot de passe{{registering()?' (12 caractères minimum)':''}}<input class="field mt-2" type="password" formControlName="password" [attr.autocomplete]="registering()?'new-password':'current-password'"></label>
      <button class="primary">{{registering()?'Créer mon compte':'Me connecter'}}</button>
      <button type="button" class="secondary" (click)="registering.set(!registering());error.set('')">{{registering()?'J’ai déjà un compte':'Créer un compte'}}</button>
    </form>
  }
</main>`})
export class ClientAccountPage implements OnInit {
  private api=inject(BookingApi);private fb=inject(FormBuilder);
  account=signal<ClientAccount|null>(null);bookings=signal<ClientBooking[]>([]);ready=signal(false);registering=signal(false);error=signal('');saved=signal(false);confirming=signal(false);
  labels=STATUS_LABELS;when=formatWhen;
  login=this.fb.nonNullable.group({name:[''],email:['',[Validators.required,Validators.email]],password:['',Validators.required]});
  profile=this.fb.nonNullable.group({name:['',Validators.required],phone:[''],address:[''],postcode:[''],city:['']});
  ngOnInit(){this.api.me().subscribe({next:a=>this.open(a),error:()=>this.ready.set(true)});}
  private open(a:ClientAccount){
    this.account.set(a);this.ready.set(true);this.error.set('');
    this.profile.setValue({name:a.name,phone:a.phone??'',address:a.address??'',postcode:a.postcode??'',city:a.city??''});
    this.api.myBookings().subscribe({next:r=>this.bookings.set(r),error:()=>this.error.set('Chargement impossible.')});
  }
  submit(){
    const v=this.login.getRawValue();
    if(this.login.invalid||(this.registering()&&(!v.name||v.password.length<12))){this.error.set('Vérifiez le nom, l’e-mail et le mot de passe.');return;}
    (this.registering()?this.api.register(v.name,v.email,v.password):this.api.login(v.email,v.password)).subscribe({
      next:a=>{this.login.reset();this.open(a);},error:e=>this.error.set(e.error?.detail||'Connexion impossible.')});
  }
  save(){if(this.profile.invalid){this.error.set('Indiquez votre nom.');return;}this.saved.set(false);this.api.saveMe(this.profile.getRawValue()).subscribe({next:a=>{this.account.set(a);this.saved.set(true);},error:()=>this.error.set('Enregistrement impossible.')});}
  logout(){this.api.logout().subscribe({next:()=>{this.account.set(null);this.bookings.set([]);}});}
  remove(){if(!this.confirming()){this.confirming.set(true);return;}this.api.deleteMe().subscribe({next:()=>{this.account.set(null);this.bookings.set([]);this.confirming.set(false);},error:()=>this.error.set('Suppression impossible.')});}
}
