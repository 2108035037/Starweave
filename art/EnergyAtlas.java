import java.awt.image.BufferedImage;
import java.nio.file.*;
import javax.imageio.ImageIO;

/** Generates original high-density player layers. Run with Java 21 from the project root. */
class EnergyAtlas {
    static final int D=4;
    static BufferedImage core, halo;
    static int mix(int a,int b,double t){
        t=Math.max(0,Math.min(1,t));
        int c=0;
        for(int i=0;i<=16;i+=8)c|=(int)Math.round(((a>>i)&255)*(1-t)+((b>>i)&255)*t)<<i;
        return c;
    }
    static double sq(double v){return v*v;}
    static void face(int x,int y,int w,int h,int part,int dir){
        boolean head=part==0, arm=part==2, leg=part==3;
        for(int j=0;j<h*D;j++) for(int i=0;i<w*D;i++){
            int edge=Math.min(Math.min(i,w*D-i-1),Math.min(j,h*D-j-1));
            double u=(i+.5)/(w*D),v=(j+.5)/(h*D),a=Math.abs(u-.5)*2;
            int base=mix(0xff45ab,0xd80891,v*.91+.2*a);
            if(dir==1||dir==3)base=mix(base,0x9e077f,.23);
            if(dir==2)base=mix(base,0xcd008f,.16);
            if(dir==5)base=0xbd1287;
            if(head && dir==0){
                base=mix(0xff62ae,0xef148f,.12+.38*a+.54*sq((v-.49)*2));
                base=mix(base,0xff80bc,.48*Math.exp(-sq(a/.56)-sq((v-.5)/.35)));
                if(v<.048+.115*a*a)base=0xb0148c;
                if(v<.023+.09*a*a)base=0xff8edd;
                if(v>.64 && v<.72 && a>.43 && a<.85)base=mix(base,0xfe218a,.43);
            }else if(head){
                base=mix(base,0xc6078a,.22);
                if(Math.abs(v-(.1+.055*Math.sin(5*u)))<.017 || j==h*D-2)base=0xff92d8;
            }else if(dir<4){
                double wave=.59+.066*Math.sin(v*6.1+part*.8);
                if(arm || leg){
                    double band=(arm?.72:.78)+.18*(1-a);
                    if(v>band)base=mix(base,0xff97e5,(v-band)*2.6);
                    if(Math.abs(v-band)<.022)base=0xff97d8;
                    if(Math.abs(v-band-.07)<.013)base=0xff77ce;
                    if(v<.4 && Math.abs(a-.66+v*.95)<.052)base=0xff6cc8;
                    if(Math.abs(u-wave)<.03 && v>.28 && v<.56)base=0xff50bc;
                }else if(dir%2==0){
                    double diamond=Math.abs(v-.337)*1.5+a*.43;
                    base=mix(base,0xff9fef,Math.max(0,1-diamond*3.4)*.87);
                    if(Math.abs(v-.49+.29*a)<.018 || Math.abs(v-.81+.22*a)<.013) base=0xff66c2;
                    if(Math.abs(diamond-.265)<.019)base=0xff86d7;
                    if((a<.09&&v>.057&&v<.70) || (Math.abs(v-.337)<.02&&a<.55))base=0xffb9f2;
                    if(diamond<.167)base=0xffabe3;
                    if(diamond<.112)base=0xfff4fd;
                    if(diamond<.064)base=0xffffff;
                }
            }
            if(edge==0)base=mix(base,0xffb4ea,.59);
            if(edge==1)base=mix(base,0xff40b7,.16);
            core.setRGB(D*x+i,D*y+j,base|0xff000000);
            int alpha=edge==0?210:edge==1?115:edge==2?54:14;
            halo.setRGB(D*x+i,D*y+j,(alpha<<24)|0xffe4fc);
        }
    }
    static void box(int x,int y,int w,int h,int d,int part){
        face(x+d,y+d,w,h,part,0);face(x+w+d,y+d,d,h,part,1);
        face(x+w+2*d,y+d,w,h,part,2);face(x,y+d,d,h,part,3);
        face(x+d,y,w,d,part,4);face(x+d+w,y,w,d,part,5);
    }
    static void plot(int x,int y,int v){
        core.setRGB(32+x,32+y,v|0xff000000);
    }
    static void portrait(boolean blink){
        // One side of the face, reflected through the bridge of the nose.
        String[] design={
            "...............*",
            "..............*W",
            "...............*",
            "....rrr.........",
            "...pllpppr......",
            "........rppp....",
            "................",
            ".lppppppp.......",
            "..lllllllp......",
            "...wwwwwkkl.....",
            "...wwwWw@kkw....",
            "...wwwww@kkw....",
            "....wwwwbggw....",
            ".....rrrrrr.....",
            "...............*",
            "...............*",
            "..............rR",
            "...............r",
            "................",
            "..........r.....",
            "...........lpppp",
            "............rrrr",
            "..............**"
        };
        for(int y=0;y<design.length;y++)for(int i=0;i<16;i++){
            char ch=design[y].charAt(i);
            if(blink && y>=7&&y<=13)ch=(i>=3&&i<=12&&y==10+(i>4&&i<11?1:0))?'l':'.';
            int color=switch(ch){
                case '*'->0xffbede; case 'W'->0xffffff; case 'l'->0x571050;
                case 'p'->0x8e095e; case 'r'->0xc61b79; case 'R'->0xa71166;
                case 'w'->0xfff7ff; case 'k'->0x590d85; case '@'->0x300747;
                case 'b'->0x9e71ff; case 'g'->0x53ffff; default->-1;
            };
            if(color>=0){plot(i,y+5,color);plot(31-i,y+5,color);}
        }
        if(!blink){plot(8,15,0xffffff);plot(22,15,0xffffff);}
    }
    public static void main(String[] args)throws Exception{
        var dir=Path.of("src/main/resources/assets/starweave/textures/entity");
        Files.createDirectories(dir);
        for(int width:new int[]{4,3})for(boolean closed:new boolean[]{false,true}){
            core=new BufferedImage(256,256,BufferedImage.TYPE_INT_ARGB);
            halo=new BufferedImage(256,256,BufferedImage.TYPE_INT_ARGB);
            box(0,0,8,8,8,0);box(16,16,8,12,4,1);
            box(40,16,width,12,4,2);box(32,48,width,12,4,2);
            box(0,16,4,12,4,3);box(16,48,4,12,4,3);
            portrait(closed);
            String variant=width==3?"_slim":"";
            ImageIO.write(core,"png",dir.resolve("aurora"+variant+(closed?"_blink":"")+".png").toFile());
            if(!closed)ImageIO.write(halo,"png",dir.resolve("field"+variant+".png").toFile());
        }
    }
}
