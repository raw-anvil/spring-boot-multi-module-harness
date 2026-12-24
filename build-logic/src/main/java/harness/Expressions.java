package harness;

import com.sun.source.tree.MemberSelectTree;
import com.sun.source.tree.MethodInvocationTree;
import java.util.Set;

final class Expressions {
    static boolean longStream(MethodInvocationTree call) {
        int operations = 0;
        while (call.getMethodSelect() instanceof MemberSelectTree method) {
            var receiver = method.getExpression().toString();
            if (Set.of("stream", "parallelStream").contains(method.getIdentifier().toString())
                    || receiver.matches("(java\\.util\\.stream\\.)?(Int|Double|Long)?Stream")) {
                return operations > 4;
            }
            operations++;
            if (!(method.getExpression() instanceof MethodInvocationTree prior)) return false;
            call = prior;
        }
        return false;
    }
}
