import { Component, OnInit, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { switchMap } from 'rxjs';
import { Api, Job, MaterialReceipt } from './api';

@Component({standalone:true,imports:[ReactiveFormsModule],template:`
<main class="p-4 max-w-3xl mx-auto space-y-5"><div><h1 class="text-2xl font-bold text-ink">Tickets matériaux</h1><p class="text-sm text-mute">Photos et PDF de vos achats</p></div>
@if(error()){<p role="alert" class="text-danger text-sm">{{error()}}</p>}
<section class="space-y-3">@for(r of receipts();track r.id){<article class="panel flex justify-between items-center gap-3"><div><div class="font-semibold">{{jobName(r.jobId)}} @if(r.totalAmount!==null){· {{r.totalAmount}} €}</div><div class="text-sm text-mute">{{format(r.createdAt)}}</div></div><button class="min-h-14 rounded-2xl border border-line bg-card px-4 text-brand font-semibold" (click)="download(r)">Fichier</button></article>}@if(receipts().length===0){<p class="panel text-mute">Aucun ticket enregistré.</p>}</section>
<form id="new-receipt" class="panel space-y-4 scroll-mt-20" [formGroup]="form" (ngSubmit)="save()"><h2 class="text-lg font-semibold">Nouveau ticket</h2>
<label class="block text-sm font-semibold">Photo ou PDF<input class="field mt-2 py-3" type="file" accept="image/jpeg,image/png,application/pdf" (change)="choose($event)"></label>
<label class="block text-sm font-semibold">Chantier (facultatif)<select class="field mt-2" formControlName="jobId"><option value="">Aucun chantier</option>@for(j of jobs();track j.id){<option [value]="j.id">{{j.title}}</option>}</select></label>
<label class="block text-sm font-semibold">Montant (€)<input class="field mt-2" type="number" min="0" step="0.01" formControlName="totalAmount"></label>
<button class="primary" [disabled]="saving()">{{saving()?'Enregistrement…':'Enregistrer le ticket'}}</button></form></main>`})
export class MaterialReceiptsPage implements OnInit {
  private api=inject(Api);private fb=inject(FormBuilder);receipts=signal<MaterialReceipt[]>([]);jobs=signal<Job[]>([]);error=signal('');saving=signal(false);file:File|null=null;
  form=this.fb.nonNullable.group({jobId:[''],totalAmount:[0,[Validators.min(0)]]});
  ngOnInit(){this.reload();this.api.jobs().subscribe({next:r=>this.jobs.set(r)});}
  reload(){this.api.materialReceipts().subscribe({next:r=>this.receipts.set(r),error:()=>this.error.set('Chargement impossible.')});}
  choose(event:Event){this.file=(event.target as HTMLInputElement).files?.item(0)??null;}
  jobName(id:string|null){return this.jobs().find(j=>j.id===id)?.title??'Ticket sans chantier';}
  format(value:string){return new Date(value).toLocaleDateString('fr-FR');}
  save(){if(!this.file||this.form.invalid){this.error.set('Sélectionnez un fichier et vérifiez le montant.');return;}this.saving.set(true);this.error.set('');const v=this.form.getRawValue();this.api.uploadFile(this.file).pipe(switchMap(file=>this.api.createMaterialReceipt({fileId:file.id,jobId:v.jobId||null,totalAmount:v.totalAmount}))).subscribe({next:()=>{this.saving.set(false);this.file=null;this.form.reset();this.reload();},error:()=>{this.saving.set(false);this.error.set('Enregistrement impossible. Vérifiez le format et la taille du fichier.');}});}
  download(receipt:MaterialReceipt){this.api.downloadFile(receipt.fileId).subscribe({next:blob=>{const url=URL.createObjectURL(blob);const link=document.createElement('a');link.href=url;link.download=`ticket-${receipt.id}`;link.click();setTimeout(()=>URL.revokeObjectURL(url),1000);},error:()=>this.error.set('Téléchargement impossible.')});}
}
