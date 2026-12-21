import { Component, OnInit, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Api, Customer, FollowUp, MaintenanceReminder, PaymentReminder } from './api';

@Component({standalone:true,imports:[ReactiveFormsModule],template:`
<main class="p-4 max-w-3xl mx-auto space-y-6">
  <div><h1 class="text-2xl font-bold text-ink">Rappels</h1><p class="text-sm text-mute">Échéances d’entretien et suivi des paiements</p></div>
  @if(error()){<p role="alert" class="text-danger text-sm">{{error()}}</p>}
  @if(api.flags()['FOLLOW_UPS']){
    <section class="space-y-3"><h2 class="text-lg font-semibold">Relances de devis programmées</h2>
      @for(r of followUps();track r.id){<div class="panel"><div class="font-semibold">{{customerName(r.customerId)}} · J+{{r.stepDays}}</div><div class="text-sm text-mute">{{format(r.dueAt)}} · {{r.status}}</div></div>}
      @if(followUps().length===0){<p class="panel text-mute">Aucune relance programmée.</p>}
      <p class="text-sm text-mute">Ces échéances sont un suivi interne. Aucun message n’est envoyé automatiquement.</p>
    </section>
  }
  @if(api.flags()['MAINTENANCE_REMINDERS']){
    <section class="space-y-3"><h2 class="text-lg font-semibold">Entretiens annuels</h2>
      @for(r of maintenance();track r.id){<div class="panel space-y-2"><div class="font-semibold">{{customerName(r.customerId)}}</div><div class="text-sm text-mute">{{format(r.dueAt)}} · tous les {{r.recurrenceMonths}} mois · {{r.status}}</div>@if(r.status==='PENDING'){<div class="flex gap-2"><button class="secondary" (click)="maintenanceStatus(r.id,'SENT')">Marquer traité</button><button class="secondary" (click)="maintenanceStatus(r.id,'CANCELLED')">Annuler</button></div>}</div>}
      @if(maintenance().length===0){<p class="panel text-mute">Aucun entretien à suivre.</p>}
      <form class="panel space-y-4" [formGroup]="maintenanceForm" (ngSubmit)="addMaintenance()"><h3 class="font-semibold">Nouvelle échéance</h3>
        <label class="block text-sm font-semibold">Client<select class="field mt-2" formControlName="customerId"><option value="">Sélectionner</option>@for(c of customers();track c.id){<option [value]="c.id">{{c.name}}</option>}</select></label>
        <label class="block text-sm font-semibold">Date prévue<input class="field mt-2" type="datetime-local" formControlName="dueAt"></label>
        <label class="block text-sm font-semibold">Récurrence (mois)<input class="field mt-2" type="number" min="1" max="120" formControlName="recurrenceMonths"></label>
        <button class="primary">Créer le rappel</button>
      </form>
    </section>
  }
  @if(api.flags()['PAYMENT_REMINDERS'] && api.session()?.role==='OWNER'){
    <section class="space-y-3"><h2 class="text-lg font-semibold">Paiements à suivre</h2>
      @for(r of payments();track r.id){<div class="panel space-y-2"><div class="font-semibold">{{customerName(r.customerId)}} · {{r.amountDue}} €</div><div class="text-sm text-mute">Échéance {{format(r.dueAt)}} · niveau {{r.level}} · {{r.status}}</div>@if(r.status==='PENDING'||r.status==='SENT'){<div class="flex gap-2"><button class="secondary" (click)="paymentStatus(r.id,'PAID')">Marquer payé</button><button class="secondary" (click)="paymentStatus(r.id,'CANCELLED')">Annuler</button></div>}</div>}
      @if(payments().length===0){<p class="panel text-mute">Aucun paiement à suivre.</p>}
      <form class="panel space-y-4" [formGroup]="paymentForm" (ngSubmit)="addPayment()"><h3 class="font-semibold">Nouveau suivi</h3>
        <label class="block text-sm font-semibold">Client<select class="field mt-2" formControlName="customerId"><option value="">Sélectionner</option>@for(c of customers();track c.id){<option [value]="c.id">{{c.name}}</option>}</select></label>
        <label class="block text-sm font-semibold">Montant dû (€)<input class="field mt-2" type="number" min="0.01" step="0.01" formControlName="amountDue"></label>
        <label class="block text-sm font-semibold">Échéance<input class="field mt-2" type="datetime-local" formControlName="dueAt"></label>
        <label class="block text-sm font-semibold">Niveau<select class="field mt-2" formControlName="level"><option [value]="1">1 · premier rappel</option><option [value]="2">2 · second rappel</option><option [value]="3">3 · dernier rappel</option></select></label>
        <button class="primary">Créer le suivi</button>
      </form>
    </section>
  }
</main>`})
export class RemindersPage implements OnInit {
  api=inject(Api);private fb=inject(FormBuilder);customers=signal<Customer[]>([]);maintenance=signal<MaintenanceReminder[]>([]);payments=signal<PaymentReminder[]>([]);followUps=signal<FollowUp[]>([]);error=signal('');
  maintenanceForm=this.fb.nonNullable.group({customerId:['',Validators.required],dueAt:['',Validators.required],recurrenceMonths:[11,[Validators.required,Validators.min(1),Validators.max(120)]]});
  paymentForm=this.fb.nonNullable.group({customerId:['',Validators.required],amountDue:[0,[Validators.required,Validators.min(0.01)]],dueAt:['',Validators.required],level:[1,[Validators.required,Validators.min(1),Validators.max(3)]]});
  ngOnInit(){this.api.customers().subscribe({next:rows=>this.customers.set(rows),error:()=>this.error.set('Clients indisponibles.')});this.reload();}
  reload(){if(this.api.flags()['FOLLOW_UPS'])this.api.followUps().subscribe({next:rows=>this.followUps.set(rows),error:()=>this.error.set('Relances indisponibles.')});if(this.api.flags()['MAINTENANCE_REMINDERS'])this.api.maintenanceReminders().subscribe({next:rows=>this.maintenance.set(rows),error:()=>this.error.set('Entretiens indisponibles.')});if(this.api.flags()['PAYMENT_REMINDERS']&&this.api.session()?.role==='OWNER')this.api.paymentReminders().subscribe({next:rows=>this.payments.set(rows),error:()=>this.error.set('Paiements indisponibles.')});}
  customerName(id:string){return this.customers().find(c=>c.id===id)?.name??'Client';}
  format(value:string){return new Date(value).toLocaleDateString('fr-FR');}
  addMaintenance(){if(this.maintenanceForm.invalid){this.error.set('Complétez le client et la date.');return;}const v=this.maintenanceForm.getRawValue();this.api.createMaintenanceReminder({...v,dueAt:new Date(v.dueAt).toISOString()}).subscribe({next:()=>{this.maintenanceForm.reset({customerId:'',dueAt:'',recurrenceMonths:11});this.error.set('');this.reload();},error:()=>this.error.set('Création de l’entretien impossible.')});}
  addPayment(){if(this.paymentForm.invalid){this.error.set('Complétez le client, le montant et la date.');return;}const v=this.paymentForm.getRawValue();this.api.createPaymentReminder({...v,dueAt:new Date(v.dueAt).toISOString()}).subscribe({next:()=>{this.paymentForm.reset({customerId:'',amountDue:0,dueAt:'',level:1});this.error.set('');this.reload();},error:()=>this.error.set('Création du suivi impossible.')});}
  maintenanceStatus(id:string,status:'SENT'|'CANCELLED'){this.api.updateMaintenanceReminder(id,status).subscribe({next:()=>this.reload(),error:()=>this.error.set('Mise à jour impossible.')});}
  paymentStatus(id:string,status:'SENT'|'PAID'|'CANCELLED'){this.api.updatePaymentReminder(id,status).subscribe({next:()=>this.reload(),error:()=>this.error.set('Mise à jour impossible.')});}
}
