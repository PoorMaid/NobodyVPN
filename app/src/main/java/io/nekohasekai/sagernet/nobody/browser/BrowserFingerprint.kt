package io.nekohasekai.sagernet.nobody.browser

import io.nekohasekai.sagernet.nobody.data.BrowserStore

object BrowserFingerprint {

    fun enabled(): Boolean =
        BrowserStore.fpCanvas || BrowserStore.fpWebgl || BrowserStore.fpAudio || BrowserStore.fpTimezone || BrowserStore.fpRects

    fun count(): Int {
        var total = 0
        if (BrowserStore.fpCanvas) total++
        if (BrowserStore.fpWebgl) total++
        if (BrowserStore.fpAudio) total++
        if (BrowserStore.fpTimezone) total++
        if (BrowserStore.fpRects) total++
        return total
    }

    fun script(): String {
        val sb = StringBuilder("(function(){")
        if (BrowserStore.fpCanvas) sb.append(CANVAS)
        if (BrowserStore.fpWebgl) sb.append(WEBGL)
        if (BrowserStore.fpAudio) sb.append(AUDIO)
        if (BrowserStore.fpTimezone) sb.append(TIMEZONE)
        if (BrowserStore.fpRects) sb.append(RECTS)
        sb.append("})()")
        return sb.toString()
    }

    private const val CANVAS = """if(!window.__nbFpc){window.__nbFpc=1;try{
var nbtd=HTMLCanvasElement.prototype.toDataURL;
HTMLCanvasElement.prototype.toDataURL=function(){
try{var c=this.getContext('2d');if(c&&this.width>0&&this.height>0){
var w=Math.min(this.width,2),h=Math.min(this.height,2);
var d=c.getImageData(0,0,w,h);
var adj=((this.width+this.height)%5)+1;
d.data[0]=(d.data[0]+adj)%255;
c.putImageData(d,0,0);
}}catch(e){}
return nbtd.apply(this,arguments);
};
}catch(e){}}"""

    private const val WEBGL = """if(!window.__nbFpw){window.__nbFpw=1;
function nbPatch(proto){try{
var g=proto.getParameter;
proto.getParameter=function(p){
if(p===37445)return 'Google Inc.';
if(p===37446)return 'ANGLE (Generic Renderer)';
return g.apply(this,arguments);
};
}catch(e){}}
try{if(window.WebGLRenderingContext)nbPatch(WebGLRenderingContext.prototype);}catch(e){}
try{if(window.WebGL2RenderingContext)nbPatch(WebGL2RenderingContext.prototype);}catch(e){}
}"""

    private const val AUDIO = """if(!window.__nbFpa){window.__nbFpa=1;try{
var nbgc=AudioBuffer.prototype.getChannelData;
AudioBuffer.prototype.getChannelData=function(){
var r=nbgc.apply(this,arguments);
try{for(var i=0;i<r.length;i+=997){r[i]=r[i]+0.0000001;}}catch(e){}
return r;
};
}catch(e){}}"""

    private const val TIMEZONE = """if(!window.__nbFpt){window.__nbFpt=1;try{
var nbro=Intl.DateTimeFormat.prototype.resolvedOptions;
Intl.DateTimeFormat.prototype.resolvedOptions=function(){
var r=nbro.apply(this,arguments);
try{r.timeZone='UTC';}catch(e){}
return r;
};
}catch(e){}try{
Date.prototype.getTimezoneOffset=function(){return 0;};
}catch(e){}}"""

    private const val RECTS = """if(!window.__nbFpr){window.__nbFpr=1;try{
var nbbr=Element.prototype.getBoundingClientRect;
Element.prototype.getBoundingClientRect=function(){
var r=nbbr.apply(this,arguments);
try{
var j=(Math.round(r.width+r.height)%3)-1;
if(window.DOMRect)return new DOMRect(r.x,r.y+j,r.width,r.height);
r.y=r.y+j;
}catch(e){}
return r;
};
}catch(e){}}"""
}