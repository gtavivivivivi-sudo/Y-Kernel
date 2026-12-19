package org.purpurmc.purpur.compat;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.FieldVisitor;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;

/** Rewrites references inside a plugin class according to a {@link CompatTable}. Only touches that plugin's bytes. */
public final class CompatRewriter {
    private CompatRewriter() {
    }

    public static byte[] rewrite(byte[] in, CompatTable t) {
        if (t == null || t.isEmpty()) {
            return in;
        }
        ClassWriter cw = new ClassWriter(0);
        new ClassReader(in).accept(new ClassRewriter(cw, t), 0);
        return cw.toByteArray();
    }

    private static final class ClassRewriter extends ClassVisitor {
        private final CompatTable t;

        ClassRewriter(ClassVisitor next, CompatTable t) {
            super(Opcodes.ASM9, next);
            this.t = t;
        }

        @Override
        public void visit(int version, int access, String name, String signature, String superName, String[] interfaces) {
            String[] ifs = null;
            if (interfaces != null) {
                ifs = new String[interfaces.length];
                for (int i = 0; i < ifs.length; i++) {
                    ifs[i] = t.mapClass(interfaces[i]);
                }
            }
            super.visit(version, access, name, t.mapDesc(signature), t.mapClass(superName), ifs);
        }

        @Override
        public FieldVisitor visitField(int access, String name, String desc, String sig, Object value) {
            return super.visitField(access, name, t.mapDesc(desc), t.mapDesc(sig), value);
        }

        @Override
        public MethodVisitor visitMethod(int access, String name, String desc, String sig, String[] exceptions) {
            String[] ex = null;
            if (exceptions != null) {
                ex = new String[exceptions.length];
                for (int i = 0; i < ex.length; i++) {
                    ex[i] = t.mapClass(exceptions[i]);
                }
            }
            MethodVisitor mv = super.visitMethod(access, name, t.mapDesc(desc), t.mapDesc(sig), ex);
            return mv == null ? null : new MethodRewriter(mv, t);
        }
    }

    private static final class MethodRewriter extends MethodVisitor {
        private final CompatTable t;

        MethodRewriter(MethodVisitor next, CompatTable t) {
            super(Opcodes.ASM9, next);
            this.t = t;
        }

        @Override
        public void visitMethodInsn(int op, String owner, String name, String desc, boolean itf) {
            super.visitMethodInsn(op, t.mapType(owner), t.mapMethod(owner, name, desc), t.mapDesc(desc), itf);
        }

        @Override
        public void visitFieldInsn(int op, String owner, String name, String desc) {
            super.visitFieldInsn(op, t.mapType(owner), t.mapField(owner, name), t.mapDesc(desc));
        }

        @Override
        public void visitTypeInsn(int op, String type) {
            super.visitTypeInsn(op, t.mapType(type));
        }

        @Override
        public void visitMultiANewArrayInsn(String desc, int dims) {
            super.visitMultiANewArrayInsn(t.mapDesc(desc), dims);
        }

        @Override
        public void visitTryCatchBlock(Label start, Label end, Label handler, String type) {
            super.visitTryCatchBlock(start, end, handler, t.mapClass(type));
        }

        @Override
        public void visitLocalVariable(String name, String desc, String sig, Label s, Label e, int index) {
            super.visitLocalVariable(name, t.mapDesc(desc), t.mapDesc(sig), s, e, index);
        }

        @Override
        public void visitFrame(int type, int numLocal, Object[] local, int numStack, Object[] stack) {
            super.visitFrame(type, numLocal, mapFrame(local), numStack, mapFrame(stack));
        }

        private Object[] mapFrame(Object[] a) {
            if (a == null) {
                return null;
            }
            Object[] r = new Object[a.length];
            for (int i = 0; i < a.length; i++) {
                r[i] = a[i] instanceof String s ? t.mapType(s) : a[i];
            }
            return r;
        }

        @Override
        public void visitLdcInsn(Object v) {
            super.visitLdcInsn(mapConstant(v));
        }

        @Override
        public void visitInvokeDynamicInsn(String name, String desc, Handle bsm, Object... args) {
            Object[] mapped = new Object[args.length];
            for (int i = 0; i < args.length; i++) {
                mapped[i] = mapConstant(args[i]);
            }
            super.visitInvokeDynamicInsn(name, t.mapDesc(desc), mapHandle(bsm), mapped);
        }

        private Object mapConstant(Object v) {
            if (v instanceof String s) {
                return t.mapDotted(s); // Class.forName("old.Name") style strings
            }
            if (v instanceof Type ty) {
                return switch (ty.getSort()) {
                    case Type.OBJECT -> Type.getObjectType(t.mapClass(ty.getInternalName()));
                    case Type.ARRAY -> Type.getType(t.mapDesc(ty.getDescriptor()));
                    case Type.METHOD -> Type.getMethodType(t.mapDesc(ty.getDescriptor()));
                    default -> ty;
                };
            }
            if (v instanceof Handle h) {
                return mapHandle(h);
            }
            return v;
        }

        private Handle mapHandle(Handle h) {
            boolean field = h.getTag() <= Opcodes.H_PUTSTATIC;
            String name = field ? t.mapField(h.getOwner(), h.getName()) : t.mapMethod(h.getOwner(), h.getName(), h.getDesc());
            return new Handle(h.getTag(), t.mapType(h.getOwner()), name, t.mapDesc(h.getDesc()), h.isInterface());
        }
    }
}
