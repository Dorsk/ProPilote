import { Component, inject, signal, OnInit } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { Api } from './api';

@Component({standalone:true,imports:[CommonModule,ReactiveFormsModule,RouterLink],template:`
<main class="min-h-screen flex items-center justify-center p-4"><section class="panel w-full max-w-md space-y-5">
<div><h1 class="text-2xl font-bold text-ink">{{registerMode?'Créer mon espace':'Connexion'}}</h1><p class="text-sm text-mute">ProPilote · Vente et chantier</p></div>
<form [formGroup]="form" (ngSubmit)="submit()" class="space-y-4">
@if(registerMode){<label class="block text-sm font-semibold">Entreprise<input class="field mt-2" formControlName="organizationName" autocomplete="organization"></label><label class="block text-sm font-semibold">Votre nom<input class="field mt-2" formControlName="displayName" autocomplete="name"></label>}
<label class="block text-sm font-semibold">Adresse e-mail<input class="field mt-2" formControlName="email" type="email" autocomplete="email"></label>
<label class="block text-sm font-semibold">Mot de passe<input class="field mt-2" formControlName="password" type="password" [attr.autocomplete]="registerMode?'new-password':'current-password'"></label>
@if(error()){<p class="text-danger text-sm" role="alert">{{error()}}</p>}
<button class="primary" [disabled]="busy()">{{busy()?'Patientez…':registerMode?'Créer mon espace':'Se connecter'}}</button></form>
<a class="block text-center text-brand min-h-14 pt-4" [routerLink]="registerMode?'/login':'/register'">{{registerMode?'Déjà inscrit ? Se connecter':'Créer un compte'}}</a>
<a class="block text-center text-brand min-h-14 pt-4" routerLink="/recherche">Vous cherchez un artisan ?</a>
</section></main>`})
export class AuthPage {
  private fb=inject(FormBuilder);private api=inject(Api);private router=inject(Router);
  registerMode=this.router.url==='/register';error=signal('');busy=signal(false);
  form=this.fb.nonNullable.group({organizationName:[''],displayName:[''],email:['',[Validators.required,Validators.email]],password:['',[Validators.required,Validators.minLength(12)]]});
  submit(){if(this.form.invalid){this.error.set('Vérifiez votre adresse e-mail et votre mot de passe (12 caractères minimum).');return;}this.busy.set(true);this.error.set('');const v=this.form.getRawValue();
    const request=this.registerMode?this.api.register(v.organizationName,v.displayName,v.email,v.password):this.api.login(v.email,v.password);
    request.subscribe({next:s=>{this.api.setSession(s);this.router.navigateByUrl('/dashboard');},error:()=>{this.busy.set(false);this.error.set('Connexion impossible. Vérifiez les informations saisies.');}});
  }
}

@Component({standalone:true,imports:[RouterLink],template:`<main class="p-4 max-w-4xl mx-auto space-y-5"><div><h1 class="text-2xl font-bold text-ink">Tableau de bord</h1><p class="text-sm text-mute">Votre activité en un coup d’œil</p></div><div class="grid gap-3 sm:grid-cols-2"><div class="panel"><p class="text-3xl font-bold text-ink">{{quotesCount()}}</p><p class="text-sm text-mute">Devis récents</p></div><div class="panel"><p class="text-3xl font-bold text-ink">{{api.flags()['QUOTES']?'Actif':'Inactif'}}</p><p class="text-sm text-mute">Module devis</p></div></div>@if(api.flags()['APPOINTMENTS']){<a routerLink="/bookings" class="secondary flex items-center justify-center">Voir les demandes en ligne</a>}@if(api.flags()['FOLLOW_UPS']||api.flags()['MAINTENANCE_REMINDERS']||api.flags()['PAYMENT_REMINDERS']){<a routerLink="/reminders" class="secondary flex items-center justify-center">Voir les rappels</a>}@if(api.flags()['MISSED_CALLS']){<a routerLink="/missed-calls" class="secondary flex items-center justify-center">Voir les appels manqués</a>}@if(api.flags()['MATERIAL_RECEIPTS']){<a routerLink="/receipts" class="secondary flex items-center justify-center">Voir les tickets matériaux</a>}@if(api.flags()['PRE_DIAGNOSTICS']){<a routerLink="/pre-diagnostics" class="secondary flex items-center justify-center">Voir les pré-diagnostics</a>}@if(api.flags()['DOCUMENT_SUMMARIES']){<a routerLink="/documents" class="secondary flex items-center justify-center">Voir les dossiers PDF</a>}@if(api.flags()['HANDOVER_REPORTS']){<a routerLink="/handovers" class="secondary flex items-center justify-center">Voir les PV de réception</a>}<a routerLink="/quotes/new" class="primary flex items-center justify-center">Nouveau devis</a></main>`})
export class DashboardPage implements OnInit {api=inject(Api);quotesCount=signal(0);ngOnInit(){this.api.quotes().subscribe({next:q=>this.quotesCount.set(q.length)});}}
