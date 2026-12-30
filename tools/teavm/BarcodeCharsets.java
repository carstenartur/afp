import java.nio.charset.Charset;
import org.teavm.model.MethodReference;
import org.teavm.model.instructions.InvokeInstruction;
import org.teavm.vm.spi.TeaVMHost;
import org.teavm.vm.spi.TeaVMPlugin;

/** TeaVM 0.14.1 lacks Charset.isSupported. Limit the fallback to ZXing's ECI lookup. */
public final class BarcodeCharsets implements TeaVMPlugin {
    @Override public void install(TeaVMHost host) {
        var probe = new MethodReference(Charset.class, "isSupported", String.class, boolean.class);
        var fallback = new MethodReference(BarcodeCharsets.class, "available", String.class, boolean.class);
        host.add((cls, context) -> {
            if (!cls.getName().equals("com.google.zxing.common.CharacterSetECI")) return;
            for (var method : cls.getMethods()) {
                var program = method.getProgram();
                if (program == null) continue;
                for (var block : program.getBasicBlocks())
                    for (var op : block)
                        if (op instanceof InvokeInstruction call && probe.equals(call.getMethod()))
                            call.setMethod(fallback);
            }
        });
    }

    public static boolean available(String name) {
        try {
            Charset.forName(name);
            return true;
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }
}
