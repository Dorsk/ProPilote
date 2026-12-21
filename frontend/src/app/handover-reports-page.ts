import { Component, ElementRef, OnInit, ViewChild, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { firstValueFrom } from 'rxjs';
import { Api, HandoverReport, Job } from './api';

@Component({standalone:true,imports:[ReactiveFormsModule],template:`
<main class="p-4 max-w-3xl mx-auto space-y-5"><div><h1 class="text-2xl font-bold text-ink">PV de réception</h1><p class="text-sm text-mute">Checklist, photos et signature sur chantier</p></div>
@if(error()){<p role="alert" class="text-danger text-sm">{{error()}}</p>}
<section class="space-y-3">@for(r of reports();track r.id){<article class="panel flex justify-between items-center gap-3"><div><div class="font-semibold">{{jobName(r.jobId)}}</div><div class="text-sm text-mute">{{r.signed?'Signé':'En attente de signature'}} · {{r.photoCount}} photo(s)</div></div>@if(r.signed){<button class="min-h-14 rounded-2xl border border-line bg-card px-4 text-brand font-semibold" (click)="download(r.id)">PDF</button>}</article>}@if(reports().length===0){<p class="panel text-mute">Aucun PV enregistré.</p>}</section>
<form class="panel space-y-4" [formGroup]="form" (ngSubmit)="save()"><h2 class="text-lg font-semibold">Nouveau PV</h2><label class="block text-sm font-semibold">Chantier<select class="field mt-2" formControlName="jobId"><option value="">Sélectionner</option>@for(j of jobs();track j.id){<option [value]="j.id">{{j.title}}</option>}</select></label>
<fieldset class="space-y-2"><legend class="text-sm font-semibold">Checklist</legend><label class="min-h-14 flex items-center gap-3"><input type="checkbox" formControlName="workChecked">Travaux vérifiés</label><label class="min-h-14 flex items-center gap-3"><input type="checkbox" formControlName="siteClean">Chantier nettoyé</label><label class="min-h-14 flex items-center gap-3"><input type="checkbox" formControlName="documentsDelivered">Documents remis</label></fieldset>
<label class="block text-sm font-semibold">Photos (0 à 3)<input class="field mt-2 py-3" type="file" accept="image/jpeg,image/png" multiple (change)="choose($event)"></label>
<div><p class="text-sm font-semibold mb-2">Signature du client</p><canvas #signatureCanvas width="320" height="160" class="w-full max-w-[320px] rounded-2xl border border-line bg-card touch-none" (pointerdown)="startDraw($event)" (pointermove)="moveDraw($event)" (pointerup)="endDraw()" (pointercancel)="endDraw()"></canvas><button type="button" class="secondary mt-2" (click)="clearSignature()">Effacer la signature</button></div>
<button class="primary" [disabled]="saving()">{{saving()?'Enregistrement…':'Signer et créer le PV'}}</button></form></main>`})
export class HandoverReportsPage implements OnInit {
  @ViewChild('signatureCanvas') canvas!:ElementRef<HTMLCanvasElement>;
  private api=inject(Api);private fb=inject(FormBuilder);reports=signal<HandoverReport[]>([]);jobs=signal<Job[]>([]);error=signal('');saving=signal(false);photos:File[]=[];signed=false;drawing=false;
  form=this.fb.nonNullable.group({jobId:['',Validators.required],workChecked:[false],siteClean:[false],documentsDelivered:[false]});
  ngOnInit(){this.reload();this.api.jobs().subscribe({next:r=>this.jobs.set(r)});}
  reload(){this.api.handoverReports().subscribe({next:r=>this.reports.set(r),error:()=>this.error.set('Chargement impossible.')});}
  jobName(id:string){return this.jobs().find(j=>j.id===id)?.title??'Chantier';}
  choose(event:Event){this.photos=Array.from((event.target as HTMLInputElement).files??[]);}
  private point(event:PointerEvent){const box=this.canvas.nativeElement.getBoundingClientRect();return {x:(event.clientX-box.left)*this.canvas.nativeElement.width/box.width,y:(event.clientY-box.top)*this.canvas.nativeElement.height/box.height};}
  startDraw(event:PointerEvent){this.drawing=true;this.signed=true;this.canvas.nativeElement.setPointerCapture(event.pointerId);const ctx=this.canvas.nativeElement.getContext('2d')!;const p=this.point(event);ctx.beginPath();ctx.moveTo(p.x,p.y);ctx.strokeStyle='#0b1a33';ctx.lineWidth=2;}
  moveDraw(event:PointerEvent){if(!this.drawing)return;const ctx=this.canvas.nativeElement.getContext('2d')!;const p=this.point(event);ctx.lineTo(p.x,p.y);ctx.stroke();}
  endDraw(){this.drawing=false;}
  clearSignature(){this.canvas.nativeElement.getContext('2d')!.clearRect(0,0,320,160);this.signed=false;}
  private signatureFile(){return new Promise<File>((resolve,reject)=>this.canvas.nativeElement.toBlob(blob=>blob?resolve(new File([blob],'signature.png',{type:'image/png'})):reject(new Error('Signature vide')),'image/png'));}
  async save(){if(this.form.invalid||!this.signed||this.photos.length>3){this.error.set('Sélectionnez un chantier, signez et ajoutez au maximum trois photos.');return;}this.saving.set(true);this.error.set('');try{const v=this.form.getRawValue();const photoFiles=await Promise.all(this.photos.map(photo=>firstValueFrom(this.api.uploadFile(photo))));const checklist=[{label:'Travaux vérifiés',done:v.workChecked},{label:'Chantier nettoyé',done:v.siteClean},{label:'Documents remis',done:v.documentsDelivered}];const report=await firstValueFrom(this.api.createHandoverReport({jobId:v.jobId,checklist,photoFileIds:photoFiles.map(f=>f.id)}));const signature=await firstValueFrom(this.api.uploadFile(await this.signatureFile()));await firstValueFrom(this.api.signHandoverReport(report.id,signature.id));this.form.reset();this.photos=[];this.clearSignature();this.reload();}catch{this.error.set('Création du PV impossible. Vérifiez les fichiers et réessayez.');}finally{this.saving.set(false);}}
  download(id:string){this.api.handoverPdf(id).subscribe({next:blob=>{const url=URL.createObjectURL(blob);const a=document.createElement('a');a.href=url;a.download=`pv-${id}.pdf`;a.click();setTimeout(()=>URL.revokeObjectURL(url),1000);},error:()=>this.error.set('Téléchargement impossible.')});}
}
