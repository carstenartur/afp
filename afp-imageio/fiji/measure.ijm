// SPDX-License-Identifier: MIT
// Select sheets.afp. A macro caller can pass the absolute file path as an argument.
path = getArgument();
if (path=="") path = File.openDialog("Select sheets.afp");
run("AFP print job...", "open=["+path+"] resolution=300 page=0 virtual");
if (nSlices!=2 || getWidth()!=600 || getHeight()!=300) exit("Expected two 600 x 300 pages");
for (i=1; i<=2; i++) {
    setSlice(i);
    black = 0;
    for (x=0; x<600; x++) {
        if ((getPixel(x,25) & 0xffffff)==0) black++;
    }
    if (black!=80*i) exit("Unexpected bar width on page "+i+": "+black);
    print("Page "+i+"  "+black+" px  "+d2s(black*25.4/300,2)+" mm");
}
return "AFP measurement passed";
