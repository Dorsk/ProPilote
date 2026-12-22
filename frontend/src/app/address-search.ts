import { Component, input, output, signal, OnDestroy } from '@angular/core';

export interface Address { label:string; name:string; postcode:string; city:string; latitude:number; longitude:number }

/**
 * Champ d'adresse avec suggestions du service public de géocodage.
 * fetch() évite d'y joindre les cookies et le jeton de l'application.
 */
@Component({selector:'app-address-search',standalone:true,template:`
<label class="block text-sm font-semibold">{{label()}}<input class="field mt-2" autocomplete="street-address" [value]="value()" (input)="type($any($event.target).value)"></label>
@if(suggestions().length){<div class="mt-2 overflow-hidden rounded-2xl border border-line">@for(s of suggestions();track s.label){<button type="button" class="block min-h-14 w-full border-b border-line bg-card px-4 text-left text-sm" (click)="pick(s)">{{s.label}}</button>}</div>}`})
export class AddressSearch implements OnDestroy {
  label=input('Adresse');value=input('');typed=output<string>();picked=output<Address>();
  suggestions=signal<Address[]>([]);private timer?:ReturnType<typeof setTimeout>;private current='';
  type(text:string){
    this.typed.emit(text);this.current=text.trim();clearTimeout(this.timer);
    if(this.current.length<5){this.suggestions.set([]);return;}
    const query=this.current;
    this.timer=setTimeout(async()=>{
      try{
        const response=await fetch('https://data.geopf.fr/geocodage/search?limit=4&q='+encodeURIComponent(query),{credentials:'omit',referrerPolicy:'no-referrer'});
        const body=await response.json();
        if(query===this.current)this.suggestions.set(body.features.map((f:{properties:Address;geometry:{coordinates:number[]}})=>({...f.properties,longitude:f.geometry.coordinates[0],latitude:f.geometry.coordinates[1]})));
      }catch{this.suggestions.set([]);}
    },300);
  }
  pick(address:Address){clearTimeout(this.timer);this.current='';this.suggestions.set([]);this.picked.emit(address);}
  ngOnDestroy(){clearTimeout(this.timer);}
}
