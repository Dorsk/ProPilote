import { AfterViewInit, Component, ElementRef, OnDestroy, effect, inject, input, signal, viewChild } from '@angular/core';
import { Router } from '@angular/router';
import * as L from 'leaflet';
import { Artisan } from './booking-api';

/**
 * Carte des résultats : fond « Plan IGN » (service public, sans clé).
 * Les positions reçues sont arrondies par le serveur : un artisan peut partir de son domicile.
 */
@Component({selector:'app-artisan-map',standalone:true,template:`
<div #map class="relative z-0 h-72 overflow-hidden rounded-2xl border border-line lg:h-96" role="region" aria-label="Carte des artisans"></div>
<p class="mt-1 text-xs text-mute">Le point bleu est votre adresse. La position des artisans est approximative (environ 1 km).</p>`})
export class ArtisanMap implements AfterViewInit, OnDestroy {
  artisans=input.required<Artisan[]>();center=input.required<{latitude:number;longitude:number}>();
  private router=inject(Router);private host=viewChild.required<ElementRef<HTMLElement>>('map');
  private map=signal<L.Map|null>(null);private markers=L.layerGroup();
  constructor(){effect(()=>this.draw());}
  ngAfterViewInit(){
    const map=L.map(this.host().nativeElement,{scrollWheelZoom:false});
    L.tileLayer('https://data.geopf.fr/wmts?SERVICE=WMTS&REQUEST=GetTile&VERSION=1.0.0&LAYER=GEOGRAPHICALGRIDSYSTEMS.PLANIGNV2&STYLE=normal&TILEMATRIXSET=PM&TILEMATRIX={z}&TILEROW={y}&TILECOL={x}&FORMAT=image/png',
      {maxZoom:18,attribution:'&copy; IGN Géoplateforme',referrerPolicy:'origin'}).addTo(map);
    this.markers.addTo(map);this.map.set(map);
  }
  ngOnDestroy(){this.map()?.remove();}
  private draw(){
    const map=this.map(),artisans=this.artisans(),center=this.center();
    if(!map)return;
    this.markers.clearLayers();
    const here:L.LatLngTuple=[center.latitude,center.longitude];
    L.circleMarker(here,{radius:8,color:'#fff',weight:3,fillColor:'#2563eb',fillOpacity:1}).bindTooltip('Votre adresse').addTo(this.markers);
    // Les artisans au même point arrondi partagent un repère, sinon ils se cacheraient les uns les autres.
    const places=new Map<string,{artisan:Artisan;rank:number}[]>();
    artisans.forEach((artisan,index)=>{const key=artisan.latitude+','+artisan.longitude;places.set(key,[...(places.get(key)??[]),{artisan,rank:index+1}]);});
    const points:L.LatLngTuple[]=[here];
    for(const group of places.values()){
      const point:L.LatLngTuple=[group[0].artisan.latitude,group[0].artisan.longitude];points.push(point);
      const label=group.map(g=>g.rank).join(', ');
      const icon=L.divIcon({className:'',iconSize:[36,36],iconAnchor:[18,18],html:`<span class="flex h-9 min-w-9 items-center justify-center rounded-full border-2 border-white bg-ink px-1 text-sm font-bold text-white shadow-lg">${label}</span>`});
      L.marker(point,{icon,title:group.map(g=>g.artisan.name).join(', ')}).bindPopup(this.popup(group)).addTo(this.markers);
    }
    map.fitBounds(L.latLngBounds(points),{padding:[32,32],maxZoom:13});
  }
  /** Construit avec textContent : les noms saisis par les artisans ne sont jamais interprétés comme du HTML. */
  private popup(group:{artisan:Artisan;rank:number}[]){
    const box=document.createElement('div');
    for(const {artisan,rank} of group){
      const link=document.createElement('a');link.href='/r/'+encodeURIComponent(artisan.slug);link.className='block py-2 font-semibold';
      link.textContent=`${rank}. ${artisan.name} · ${artisan.distanceKm} km`;
      link.addEventListener('click',event=>{event.preventDefault();this.router.navigate(['/r',artisan.slug]);});
      box.append(link);
    }
    return box;
  }
}
