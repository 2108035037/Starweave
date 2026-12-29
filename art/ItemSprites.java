import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
import java.io.File;

// Compile-time 16 px palette sprites. Run from project root with java art/ItemSprites.java.
class ItemSprites {
    public static void main(String[] args) throws Exception {
        sprite("codex",
          "................",
          "......kkkkkkk...",
          "...kkkggpppgk...",
          "..kgpppppppgkk..",
          "..kGpqvvvpppwk..",
          "..kGpvvbvpppwk..",
          "..kGpvbWbvppwk..",
          "..kGpbWWWbbpwk..",
          "..kGpqbWbvppwk..",
          "..kGppvbvpppwk..",
          "..kGppvpppgkgk..",
          "..kgpggkkkwwgk..",
          "..kGkkwwwwggkk..",
          "...kggggkkkvk...",
          "....kkkk..q.k...",
          "................");
        sprite("elixir",
          "................",
          "......kkkk......",
          ".....kgGGgk.....",
          ".....kgggGk.....",
          "....kWWwwwbk....",
          ".....kWkkbk.....",
          ".....kwpqbk.....",
          "....kWpppvbk....",
          "...kWbqvqbvbk...",
          "..kWbWvvbbvvbk..",
          "..kWbqvWqvvpqk..",
          "..kwvqbWbqvpqk..",
          "..kbvvqvqqppbk..",
          "...kbvpvvppbk...",
          "....kbbbbbbk....",
          ".....kkkkkk.....");
    }
    static void sprite(String name,String...rows)throws Exception{
        int[] colors={0,0x211934,0x503774,0x9053B9,0xD868CF,0x68DBFA,0xF7F6DB,0xE6CB9A,0xAD744A,0xF7C571};
        var im=new BufferedImage(16,16,BufferedImage.TYPE_INT_ARGB);
        for(int y=0;y<16;y++){
            if(rows[y].length()!=16)throw new IllegalArgumentException(name+" "+y);
            for(int x=0;x<16;x++){
                int idx=".kpvq bWwgG".replace(" ","").indexOf(rows[y].charAt(x));
                im.setRGB(x,y,idx==0?0:0xff000000|colors[idx]);
            }
        }
        ImageIO.write(im,"PNG",new File("src/main/resources/assets/starweave/textures/item/"+name+".png"));
    }
}
