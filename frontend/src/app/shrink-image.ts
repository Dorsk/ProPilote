import { from, Observable } from 'rxjs';

const MAX_SIDE=2000;

/** Réduit une photo JPEG avant l'envoi. En cas d'échec, l'original part et le serveur le réduit. */
async function shrink(file:File):Promise<File>{
  if(file.type!=='image/jpeg')return file;
  try{
    const image=await createImageBitmap(file,{imageOrientation:'from-image'});
    const scale=Math.min(1,MAX_SIDE/Math.max(image.width,image.height));
    const canvas=document.createElement('canvas');
    canvas.width=Math.round(image.width*scale);canvas.height=Math.round(image.height*scale);
    canvas.getContext('2d')!.drawImage(image,0,0,canvas.width,canvas.height);
    image.close();
    const blob=await new Promise<Blob|null>(resolve=>canvas.toBlob(resolve,'image/jpeg',0.85));
    return blob&&blob.size<file.size?new File([blob],file.name,{type:'image/jpeg'}):file;
  }catch{return file;}
}

/** Traite les photos une par une pour ne pas saturer la mémoire d'un téléphone. */
export function shrinkImages(files:File[]):Observable<File[]>{
  return from((async()=>{const result:File[]=[];for(const file of files)result.push(await shrink(file));return result;})());
}
