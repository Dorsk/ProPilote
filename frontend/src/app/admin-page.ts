import { Component, OnInit, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Api, AdminOverview } from './api';
import { CompanyProfileForm } from './company-profile-form';
import { AdminActivityPanel } from './admin-activity';
import { AdminLogPanel } from './admin-log';
import { BillingPanel } from './billing-panel';
import { CompanyLogo } from './company-logo';
import { ActivatedRoute, Router } from '@angular/router';

const TABS=[{id:'company',label:'Entreprise'},{id:'team',label:'Équipe'},{id:'modules',label:'Modules'},{id:'billing',label:'Abonnement'},{id:'activity',label:'Activité'}];
const labels:Record<string,string>={QUOTES:'Devis',PRE_DIAGNOSTICS:'Pré-diagnostic',APPOINTMENTS:'Planning',FOLLOW_UPS:'Relances devis',MISSED_CALLS:'Appels manqués',MATERIAL_RECEIPTS:'Tickets matériaux',INVENTORY:'Stock',DOCUMENT_SUMMARIES:'Synthèse CCTP',HANDOVER_REPORTS:'PV de réception',MAINTENANCE_REMINDERS:'Entretiens annuels',PAYMENT_REMINDERS:'Litiges et impayés'};

function initialTab(tab:string|null,fromPayment:boolean){return fromPayment?'billing':TABS.some(t=>t.id===tab)?tab!:'company';}

@Component({standalone:true,imports:[ReactiveFormsModule,CompanyProfileForm,AdminActivityPanel,AdminLogPanel,BillingPanel,CompanyLogo],template:`
<main class="p-4 max-w-3xl mx-auto space-y-5">
  <div><h1 class="text-2xl font-bold text-ink">Administration</h1><p class="text-sm text-mute">{{data()?.organizationName}}</p></div>
  @if(error()){<p role="alert" class="text-sm text-danger">{{error()}}</p>}
  @if(success()){<p role="status" class="text-sm text-ink">{{success()}}</p>}
  @if(loading()){<p class="panel text-mute">Chargement…</p>}
  @if(data();as info){
    <nav aria-label="Rubriques d’administration" class="flex gap-2 overflow-x-auto pb-1">
      @for(t of tabs;track t.id){<button type="button" class="min-h-14 shrink-0 rounded-2xl border px-4 font-semibold" [class]="tab()===t.id?'border-brand bg-brand text-white':'border-line bg-card text-brand'" [attr.aria-current]="tab()===t.id?'page':null" (click)="open(t.id)">{{t.label}}</button>}
    </nav>
    <div class="space-y-5" [hidden]="tab()!=='company'"><app-company-profile-form (saved)="reload()" /><app-company-logo /></div>
    @if(tab()==='billing'){<app-billing-panel />}
    @if(tab()==='team'){
    <section class="space-y-3"><h2 class="text-lg font-semibold">Équipe</h2>
      @for(member of info.members;track member.id){<div class="panel"><div class="font-semibold">{{member.displayName}} <span class="text-sm text-mute">· {{member.role}}</span></div><div class="text-sm text-mute">{{member.email}}{{member.active?'':' · désactivé'}}</div>@if(member.role==='TECH'){<button type="button" class="secondary mt-2" (click)="setActive(member.id,!member.active)" [disabled]="saving()">{{member.active?'Désactiver l’accès':'Réactiver l’accès'}}</button>}</div>}
      <form class="panel space-y-4" [formGroup]="form" (ngSubmit)="addTech()"><h3 class="font-semibold">Ajouter un technicien</h3>
        <label class="block text-sm font-semibold">Nom<input class="field mt-2" formControlName="displayName" autocomplete="name"></label>
        <label class="block text-sm font-semibold">Adresse e-mail<input class="field mt-2" type="email" formControlName="email" autocomplete="email"></label>
        <label class="block text-sm font-semibold">Mot de passe initial<input class="field mt-2" type="password" formControlName="password" autocomplete="new-password"></label>
        <p class="text-sm text-mute">Communiquez ce mot de passe au technicien par un canal sûr.</p>
        <button class="primary" [disabled]="saving()">{{saving()?'Enregistrement…':'Ajouter le technicien'}}</button>
      </form>
    </section>
    }
    @if(tab()==='modules'){
    <section class="panel"><p class="text-sm text-mute">Quota IA ce mois : {{info.aiUsed}} / {{info.aiMonthlyQuota}} requêtes</p></section>
    <section class="space-y-3"><h2 class="text-lg font-semibold">Modules</h2>
      @for(module of info.modules;track module.feature){<div class="panel flex items-center justify-between gap-3"><div><div class="font-semibold">{{label(module.feature)}}</div><div class="text-sm text-mute">{{module.available?(module.enabled?'Actif':'Inactif'):'À venir'}}</div></div>
        @if(module.available){<button class="min-h-14 rounded-2xl border border-line bg-card px-4 text-brand font-semibold" (click)="toggle(module.feature,!module.enabled)" [disabled]="saving()">{{module.enabled?'Désactiver':'Activer'}}</button>}
      </div>}
    </section>
    }
    @if(tab()==='activity'){<app-admin-log /><app-admin-activity />}
  }
</main>`})
export class AdminPage implements OnInit {
  private api=inject(Api);private fb=inject(FormBuilder);private router=inject(Router);private route=inject(ActivatedRoute);
  tabs=TABS;tab=signal(initialTab(this.route.snapshot.queryParamMap.get('tab'),this.route.snapshot.queryParamMap.has('billing')));
  open(id:string){this.tab.set(id);this.success.set('');this.error.set('');this.router.navigate([],{relativeTo:this.route,queryParams:{tab:id},replaceUrl:true});}
  data=signal<AdminOverview|null>(null);loading=signal(true);saving=signal(false);error=signal('');success=signal('');
  form=this.fb.nonNullable.group({displayName:['',Validators.required],email:['',[Validators.required,Validators.email]],password:['',[Validators.required,Validators.minLength(12)]]});
  label(flag:string){return labels[flag]??flag;}
  ngOnInit(){this.reload();}
  reload(){this.api.adminOverview().subscribe({next:value=>{this.data.set(value);this.loading.set(false);},error:()=>{this.loading.set(false);this.error.set('Impossible de charger l’administration.');}});}
  addTech(){if(this.form.invalid){this.error.set('Renseignez le nom, un e-mail valide et un mot de passe de 12 caractères minimum.');return;}this.saving.set(true);this.error.set('');const v=this.form.getRawValue();this.api.createTech(v.displayName,v.email,v.password).subscribe({next:()=>{this.form.reset();this.saving.set(false);this.success.set('Technicien ajouté.');this.reload();},error:()=>{this.saving.set(false);this.error.set('Création impossible. Vérifiez que cette adresse n’est pas déjà utilisée.');}});}
  setActive(id:string,active:boolean){this.saving.set(true);this.error.set('');this.api.setMemberActive(id,active).subscribe({next:()=>{this.saving.set(false);this.success.set(active?'Accès réactivé.':'Accès désactivé.');this.reload();},error:()=>{this.saving.set(false);this.error.set('Modification impossible.');}});}
  toggle(feature:string,enabled:boolean){this.saving.set(true);this.error.set('');this.api.setFeature(feature,enabled).subscribe({next:()=>{this.saving.set(false);this.success.set('Module mis à jour.');this.reload();},error:()=>{this.saving.set(false);this.error.set('Modification impossible.');}});}
}
