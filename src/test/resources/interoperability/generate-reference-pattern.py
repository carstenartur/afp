"""Generate an original asymmetric RGB test pattern; no external assets."""
from pathlib import Path
import sys
from PIL import Image, ImageDraw

def main():
    target = Path(sys.argv[1])
    target.parent.mkdir(parents=True, exist_ok=True)
    image = Image.new("RGB", (72, 48), "white")
    draw = ImageDraw.Draw(image)
    draw.rectangle((0, 0, 35, 23), fill="red")
    draw.rectangle((36, 0, 71, 23), fill="green")
    draw.rectangle((0, 24, 35, 47), fill="blue")
    draw.rectangle((36, 24, 71, 47), fill="yellow")
    draw.rectangle((4, 4, 11, 11), fill="black")
    image.save(target)

if __name__ == "__main__":
    main()
