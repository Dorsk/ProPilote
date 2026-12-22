import { Component, OnDestroy, OnInit, inject, signal } from '@angular/core';
import { Api } from './api';

@Component({selector:'app-company-logo',standalone:true,template:`
<section class="panel space-y-3"><h2 class="text-lg font-semibold">Logo</h2>
  <p class="text-sm text-mute">Affiché en haut des devis. PNG ou JPEG, 1 Mo au maximum.</p>
  @if(url()){<img [src]="url()" alt="Logo de l’entreprise" class="max-h-24 max-w-full">}
  <label class="block text-sm font-semibold">{{url()?'Remplacer le logo':'Choisir un logo'}}<input class="field mt-2 py-4" type="file" accept="image/png,image/jpeg" (change)="upload($event)" [disabled]="busy()"></label>
  @if(url()){<button type="button" class="secondary" (click)="remove()" [disabled]="busy()">Retirer le logo</button>}
  @if(error()){<p role="alert" class="text-sm text-danger">{{error()}}</p>}
</section>`})
export class CompanyLogo implements OnInit, OnDestroy {
  private api=inject(Api);url=signal('');busy=signal(false);error=signal('');
  ngOnInit(){this.load();}
  ngOnDestroy(){this.show('');}
  upload(event:Event){
    const input=event.target as HTMLInputElement,file=input.files?.[0];input.value='';
    if(!file)return;
    if(file.size>1_000_000){this.error.set('Ce fichier dépasse 1 Mo.');return;}
    this.busy.set(true);this.error.set('');
    this.api.uploadLogo(file).subscribe({next:()=>this.load(),error:()=>{this.busy.set(false);this.error.set('Image refusée. Utilisez un PNG ou un JPEG.');}});
  }
  remove(){this.busy.set(true);this.error.set('');this.api.deleteLogo().subscribe({next:()=>{this.show('');this.busy.set(false);},error:()=>{this.busy.set(false);this.error.set('Suppression impossible.');}});}
  private load(){this.api.logo().subscribe({next:blob=>{this.show(blob&&blob.size?URL.createObjectURL(blob):'');this.busy.set(false);},error:()=>this.busy.set(false)});}
  private show(url:string){if(this.url())URL.revokeObjectURL(this.url());this.url.set(url);}
}
