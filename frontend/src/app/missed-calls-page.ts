import { Component, OnInit, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Api, Customer, MissedCall } from './api';

@Component({standalone:true,imports:[ReactiveFormsModule],template:`
<main class="p-4 max-w-3xl mx-auto space-y-5"><div><h1 class="text-2xl font-bold text-ink">Appels manqués</h1><p class="text-sm text-mute">Retrouvez les demandes à rappeler</p></div>
@if(error()){<p role="alert" class="text-danger text-sm">{{error()}}</p>}
<section class="space-y-3">@for(call of calls();track call.id){<article class="panel space-y-1"><div class="font-semibold">{{call.callerPhone}}</div><div class="text-sm text-mute">{{format(call.calledAt)}} @if(call.customerId){· {{customerName(call.customerId!)}}}</div>@if(call.summary){<p class="text-sm text-ink">{{call.summary}}</p>}@if(call.transcription){<p class="text-sm text-mute">{{call.transcription}}</p>}</article>}@if(calls().length===0){<p class="panel text-mute">Aucun appel à suivre.</p>}</section>
<form class="panel space-y-4" [formGroup]="form" (ngSubmit)="save()"><h2 class="text-lg font-semibold">Ajouter un appel</h2>
<label class="block text-sm font-semibold">Téléphone<input class="field mt-2" type="tel" formControlName="callerPhone"></label>
<label class="block text-sm font-semibold">Date et heure<input class="field mt-2" type="datetime-local" formControlName="calledAt"></label>
<label class="block text-sm font-semibold">Client (facultatif)<select class="field mt-2" formControlName="customerId"><option value="">Non identifié</option>@for(c of customers();track c.id){<option [value]="c.id">{{c.name}}</option>}</select></label>
<label class="block text-sm font-semibold">Transcription ou note<textarea class="field mt-2 py-4" rows="3" formControlName="transcription"></textarea></label>
<label class="block text-sm font-semibold">Résumé<textarea class="field mt-2 py-4" rows="2" formControlName="summary"></textarea></label>
<button class="primary">Enregistrer l’appel</button></form></main>`})
export class MissedCallsPage implements OnInit {private api=inject(Api);private fb=inject(FormBuilder);calls=signal<MissedCall[]>([]);customers=signal<Customer[]>([]);error=signal('');form=this.fb.nonNullable.group({callerPhone:['',Validators.required],calledAt:['',Validators.required],customerId:[''],transcription:[''],summary:['']});ngOnInit(){this.reload();this.api.customers().subscribe({next:r=>this.customers.set(r)});}reload(){this.api.missedCalls().subscribe({next:r=>this.calls.set(r),error:()=>this.error.set('Chargement impossible.')});}customerName(id:string){return this.customers().find(c=>c.id===id)?.name??'Client';}format(value:string){return new Date(value).toLocaleString('fr-FR');}save(){if(this.form.invalid){this.error.set('Indiquez le numéro et la date de l’appel.');return;}const v=this.form.getRawValue();this.api.createMissedCall({...v,customerId:v.customerId||null,calledAt:new Date(v.calledAt).toISOString()}).subscribe({next:()=>{this.form.reset();this.error.set('');this.reload();},error:()=>this.error.set('Enregistrement impossible.')});}}
