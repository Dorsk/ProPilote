import { Component, inject, signal, OnInit } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { Api } from './api';

@Component({standalone:true,imports:[CommonModule,ReactiveFormsModule,RouterLink],template:`
<main class="min-h-screen flex flex-col items-center justify-center gap-4 p-4"><a routerLink="/" class="flex min-h-12 items-center gap-2 text-lg font-bold text-ink"><img src="/icon-192.png" alt="" class="h-8 w-8 rounded-lg">ProPilote</a><section class="panel w-full max-w-md space-y-5">
<nav aria-label="Type de compte" class="grid grid-cols-2 gap-1 rounded-2xl bg-bg p-1 text-center text-sm font-semibold"><a routerLink="/compte" class="flex min-h-12 items-center justify-center rounded-xl text-mute">Particulier</a><span aria-current="page" class="flex min-h-12 items-center justify-center rounded-xl bg-card text-brand shadow-sm">Professionnel</span></nav>
<div><h1 class="text-2xl font-bold text-ink">{{registerMode?'Créer mon espace':'Connexion professionnelle'}}</h1><p class="text-sm text-mute">{{registerMode?'Vos réservations, devis et chantiers au même endroit.':'Accédez à vos réservations, devis et chantiers.'}}</p></div>
<form [formGroup]="form" (ngSubmit)="submit()" class="space-y-4">
@if(registerMode){<label class="block text-sm font-semibold">Entreprise<input class="field mt-2" formControlName="organizationName" autocomplete="organization"></label><label class="block text-sm font-semibold">Votre nom<input class="field mt-2" formControlName="displayName" autocomplete="name"></label>}
<label class="block text-sm font-semibold">Adresse e-mail<input class="field mt-2" formControlName="email" type="email" autocomplete="email"></label>
<label class="block text-sm font-semibold">Mot de passe<input class="field mt-2" formControlName="password" type="password" [attr.autocomplete]="registerMode?'new-password':'current-password'"></label>
@if(error()){<p class="text-danger text-sm" role="alert">{{error()}}</p>}
<button class="primary" [disabled]="busy()">{{busy()?'Patientez…':registerMode?'Créer mon espace':'Se connecter'}}</button></form>
<a class="block text-center text-brand min-h-14 pt-4" [routerLink]="registerMode?'/login':'/register'">{{registerMode?'Déjà inscrit ? Se connecter':'Créer un compte'}}</a>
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

